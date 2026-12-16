package com.pettagam.app.ai

import com.pettagam.app.db.Db
import com.pettagam.app.db.EntryInput
import com.pettagam.app.db.Investment
import com.pettagam.app.db.Transaction
import com.pettagam.app.db.deleteEntry
import com.pettagam.app.db.getAccount
import com.pettagam.app.db.getInvestment
import com.pettagam.app.db.getInvestmentEntry
import com.pettagam.app.db.listAccounts
import com.pettagam.app.db.listCategories
import com.pettagam.app.db.listInvestmentEntries
import com.pettagam.app.db.listInvestments
import com.pettagam.app.db.save
import com.pettagam.app.db.saveEntry
import com.pettagam.app.db.softDelete
import com.pettagam.app.lib.calendarOf
import com.pettagam.app.lib.parseDate
import com.pettagam.app.lib.usesUnits
import com.pettagam.app.db.holdingOf
import org.json.JSONObject
import java.util.Calendar
import java.util.UUID

/*
 * Entries the assistant prepares. It only fills in a draft; the user sees it as a card and nothing is written until
 * they tap Save (saveDraft). The draft's id becomes the entry's id, so saving twice writes one entry.
 */

/** status: "new" | "saving" | "saved" | "edited" (opened in the form) | "replaced" (corrected by a later one) | "undone" */
data class EntryDraft(
  val id: String,
  /** "expense" | "income" | "transfer", or an investment entry's kind: "buy" | "contribution" | "sell" | "payout" | "dividend" | "interest" */
  val type: String,
  val amount: Double,
  val date: Long,
  val accountId: String?,
  val accountName: String?,
  /** Transfers: the account it goes to. */
  val toId: String? = null,
  val toName: String? = null,
  val investmentId: String? = null,
  val investmentName: String? = null,
  val units: Double? = null,
  val categoryId: String? = null,
  val categoryName: String? = null,
  val merchant: String? = null,
  val note: String? = null,
  /** An entry of the same amount is already there around that day. */
  val duplicate: Boolean = false,
  val status: String = "new",
) {
  val open get() = status == "new"
}

fun EntryDraft.toJson(): JSONObject = JSONObject().put("id", id).put("type", type).put("amount", amount).put("date", date).putOpt("accountId", accountId).putOpt("accountName", accountName)
  .putOpt("toId", toId).putOpt("toName", toName).putOpt("investmentId", investmentId).putOpt("investmentName", investmentName).putOpt("units", units)
  .putOpt("categoryId", categoryId).putOpt("categoryName", categoryName).putOpt("merchant", merchant).putOpt("note", note).put("duplicate", duplicate).put("status", if (status == "saving") "new" else status)

fun draftOf(j: JSONObject) = EntryDraft(
  j.optString("id"), j.optString("type"), j.optDouble("amount", 0.0), j.optLong("date"), j.text("accountId"), j.text("accountName"), j.text("toId"), j.text("toName"),
  j.text("investmentId"), j.text("investmentName"), if (j.has("units")) j.optDouble("units") else null, j.text("categoryId"), j.text("categoryName"), j.text("merchant"), j.text("note"),
  j.optBoolean("duplicate"), j.optString("status", "new"),
)

private val IN = setOf("sell", "payout", "dividend", "interest") // money coming back from an investment

private fun amountOf(a: JSONObject): Double =
  a.optDouble("amount", 0.0).takeIf { it.isFinite() && it > 0 && it < 1e12 } ?: throw ToolError("amount must be a positive number of rupees")

/** Now for today, noon for any other day: as the transaction form does. */
private fun dateOf(a: JSONObject, now: Long): Long {
  val day = a.text("date")?.let { parseDate(it) ?: throw ToolError("date must look like 2026-12-16") } ?: return now
  val c = calendarOf(day); val n = calendarOf(now)
  if (day > now + 366 * 86_400_000L) throw ToolError("That date is more than a year ahead")
  return if (c.get(Calendar.YEAR) == n.get(Calendar.YEAR) && c.get(Calendar.DAY_OF_YEAR) == n.get(Calendar.DAY_OF_YEAR)) now else day + 12 * 3_600_000L
}

/** The one whose (masked) name matches exactly, else the only one containing the words. */
private fun <T> pick(what: String, wanted: String, all: List<T>, name: (T) -> String): T {
  val w = wanted.trim()
  all.find { name(it).equals(w, true) || mask(name(it)).equals(w, true) }?.let { return it }
  val near = all.filter { name(it).contains(w, true) || mask(name(it))!!.contains(w, true) }
  return near.singleOrNull() ?: throw ToolError("${if (near.isEmpty()) "No" else "More than one"} $what matches \"$w\". Choose from: ${all.joinToString(", ") { mask(name(it)) ?: "" }}. Ask the user if unsure.")
}

private suspend fun looksRepeated(db: Db, amount: Double, date: Long, accountId: String?) = db.first(
  "SELECT 1 FROM transactions WHERE deleted = 0 AND ABS(amount - ?) < 0.01 AND ABS(date - ?) < ? AND (? IS NULL OR account_id = ? OR to_account_id = ?) LIMIT 1",
  listOf(amount, date, 36 * 3_600_000L, accountId, accountId, accountId),
) != null

suspend fun draftTransaction(db: Db, a: JSONObject, now: Long): EntryDraft {
  val type = a.optString("type").takeIf { it in listOf("expense", "income", "transfer") } ?: throw ToolError("type must be expense, income or transfer")
  val accounts = listAccounts(db)
  if (accounts.isEmpty()) throw ToolError("There are no accounts yet: the user must add one in More → Accounts first")
  val account = pick("account", a.text("account") ?: throw ToolError("Which account? Ask the user. Accounts: ${accounts.joinToString(", ") { mask(it.name) ?: "" }}"), accounts) { it.name }
  val to = if (type == "transfer") pick("account", a.text("to_account") ?: throw ToolError("A transfer needs to_account"), accounts) { it.name } else null
  if (to?.id == account.id) throw ToolError("The two accounts must differ")
  val category = if (type == "transfer") null else a.text("category")?.let { c -> pick("$type category", c, listCategories(db).filter { it.kind == type }) { it.name } }
  val amount = amountOf(a)
  val date = dateOf(a, now)
  return EntryDraft(
    UUID.randomUUID().toString(), type, amount, date, account.id, account.name, to?.id, to?.name, categoryId = category?.id, categoryName = category?.name,
    merchant = a.text("merchant")?.trim()?.take(80), note = a.text("note")?.trim()?.take(300), duplicate = looksRepeated(db, amount, date, account.id),
  )
}

suspend fun draftInvestmentEntry(db: Db, a: JSONObject, now: Long): EntryDraft {
  val kinds = listOf("buy", "contribution", "sell", "payout", "dividend", "interest")
  val kind = a.optString("kind").takeIf { it in kinds } ?: throw ToolError("kind must be one of ${kinds.joinToString(", ")}")
  val all = listInvestments(db)
  if (all.isEmpty()) throw ToolError("There are no investments yet: the user must add one on the Invest tab first")
  val inv = pick("investment", a.text("investment") ?: throw ToolError("Which investment?"), all) { it.name }
  if (inv.type == "chit") throw ToolError("Chit months need the auction discount: tell the user to record it on the chit's own page (Invest tab)")
  val account = a.text("account")?.let { n -> pick("account", n, listAccounts(db)) { it.name } }
  val units = a.optDouble("units").takeIf { it.isFinite() && it > 0 && usesUnits(inv.type) }
  if (kind == "sell" && usesUnits(inv.type) && units == null && (holdingOf(inv, listInvestmentEntries(db, inv.id), now).units ?: 0.0) > 0) throw ToolError("How many units (or grams) were sold? Ask the user: it's needed for the profit")
  val amount = amountOf(a)
  val date = dateOf(a, now)
  return EntryDraft(
    UUID.randomUUID().toString(), kind, amount, date, account?.id, account?.name, investmentId = inv.id, investmentName = inv.name, units = units,
    note = a.text("note")?.trim()?.take(300), duplicate = looksRepeated(db, amount, date, inv.id) || (account != null && looksRepeated(db, amount, date, account.id)),
  )
}

/** Money goes from → to, as the card shows it. Null = outside the app (a shop, an employer, or not recorded). */
val EntryDraft.route: Pair<String?, String?>
  get() = when {
    investmentId != null -> if (type in IN) investmentName to accountName else accountName to investmentName
    type == "income" -> merchant to accountName
    type == "transfer" -> accountName to toName
    else -> accountName to merchant
  }

/** Write the draft as a normal entry. Throws with a plain reason if its account or investment has gone since. */
suspend fun saveDraft(db: Db, d: EntryDraft) {
  if (d.accountId != null && getAccount(db, d.accountId) == null) throw Exception("${d.accountName} was deleted")
  if (d.investmentId != null) {
    val inv: Investment = getInvestment(db, d.investmentId) ?: throw Exception("${d.investmentName} was deleted")
    saveEntry(db, inv, EntryInput(id = d.id, kind = d.type, date = d.date, amount = d.amount, units = d.units, note = d.note, accountId = d.accountId))
    return
  }
  if (d.toId != null && getAccount(db, d.toId) == null) throw Exception("${d.toName} was deleted")
  save(db, Transaction(id = d.id, type = d.type, amount = d.amount, accountId = d.accountId ?: throw Exception("No account"), toAccountId = d.toId, categoryId = d.categoryId, date = d.date, merchant = d.merchant, note = d.note))
}

suspend fun undoDraft(db: Db, d: EntryDraft) {
  if (d.investmentId != null) getInvestmentEntry(db, d.id)?.let { deleteEntry(db, it) } else softDelete(db, "transactions", d.id)
}
