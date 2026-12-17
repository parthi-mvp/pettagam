package com.pettagam.app.ai

import com.pettagam.app.lib.parseDetails
import com.pettagam.app.lib.officialRate
import com.pettagam.app.lib.puritiesOf
import com.pettagam.app.lib.incomeOf
import com.pettagam.app.lib.incomePrincipal
import com.pettagam.app.lib.incomePlan
import com.pettagam.app.budget.listBudgets
import com.pettagam.app.catalog.matchBank
import com.pettagam.app.catalog.networkById
import com.pettagam.app.db.ACCOUNT_TYPE_LABELS
import com.pettagam.app.db.Account
import com.pettagam.app.db.Budget
import com.pettagam.app.db.Db
import com.pettagam.app.db.EntryInput
import com.pettagam.app.db.Goal
import com.pettagam.app.db.INVESTMENT_TYPE_LABELS
import com.pettagam.app.db.Investment
import com.pettagam.app.db.Transaction
import com.pettagam.app.db.deleteEntry
import com.pettagam.app.db.getAccount
import com.pettagam.app.db.getInvestment
import com.pettagam.app.db.getInvestmentEntry
import com.pettagam.app.db.isCardLike
import com.pettagam.app.db.isLiability
import com.pettagam.app.db.isPersonal
import com.pettagam.app.db.listAccounts
import com.pettagam.app.db.listCategories
import com.pettagam.app.db.listInvestmentEntries
import com.pettagam.app.db.listInvestments
import com.pettagam.app.db.save
import com.pettagam.app.db.saveEntry
import com.pettagam.app.db.softDelete
import com.pettagam.app.lib.Details
import com.pettagam.app.lib.PAYOUTS
import com.pettagam.app.lib.Schedule
import com.pettagam.app.lib.addMonths
import com.pettagam.app.lib.calendarOf
import com.pettagam.app.lib.payoutKind
import com.pettagam.app.lib.defaultInflowKind
import com.pettagam.app.lib.fdAccruedValue
import com.pettagam.app.lib.hasPayoutMode
import com.pettagam.app.lib.hasPurity
import com.pettagam.app.lib.infoJson
import com.pettagam.app.lib.infoOf
import com.pettagam.app.lib.isFdLike
import com.pettagam.app.lib.parseDate
import com.pettagam.app.lib.scheduleOf
import com.pettagam.app.lib.taxSaverOf
import com.pettagam.app.lib.toInputDate
import com.pettagam.app.lib.usesMaturity
import com.pettagam.app.lib.usesRate
import com.pettagam.app.lib.usesUnits
import com.pettagam.app.db.holdingOf
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.UUID

/*
 * Entries the assistant prepares. It only fills in a draft; the user sees it as a card and nothing is written until
 * they tap Save (saveDraft). The draft's id becomes the entry's id, so saving twice writes one entry.
 */

val RECORDS = setOf("account", "budget", "goal")

/** A holding the user doesn't have yet. Dates in epoch ms; `every` months between regular payments of `regular` rupees. */
data class NewInvestment(
  val type: String, val institution: String? = null, val rate: Double? = null, val maturity: Long? = null, val payout: String? = null,
  val regular: Double? = null, val every: Int = 1, val next: Long? = null, val purity: String? = null, val taxSaver: Boolean = false,
  /** Payments already made, from a document: one entry each. Empty: the whole amount on the start date. */
  val payments: List<Payment> = emptyList(),
  /** The final regular payment. */
  val last: Long? = null,
  /** What the papers say it pays at maturity. */
  val maturityAmount: Double? = null,
  val info: List<Pair<String, String>> = emptyList(),
  /** What it has paid out so far while it runs. */
  val payouts: List<Payment> = emptyList(),
  /** What it pays out regularly from here on. */
  val income: Schedule? = null,
)

data class Payment(val date: Long, val amount: Double, val units: Double? = null)

fun paymentsJson(all: List<Payment>) = JSONArray(all.map { JSONObject().put("date", it.date).put("amount", it.amount).putOpt("units", it.units) })
fun paymentsOf(a: JSONArray?) = a.mapObjects { Payment(it.optLong("date"), it.optDouble("amount"), if (it.has("units")) it.optDouble("units") else null) }

/** status: "new" | "saving" | "saved" | "edited" (opened in the form) | "replaced" (corrected by a later one) | "undone" */
data class EntryDraft(
  val id: String,
  /** "expense" | "income" | "transfer", "create" (a new investment, see `create`), "account" | "budget" | "goal" (see `fields`), or an investment entry's kind: "buy" | "contribution" | "sell" | "payout" | "dividend" | "interest" */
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
  /** type "create": the investment to add; its first entry is `amount` on `date`. */
  val create: NewInvestment? = null,
  /** Accounts, budgets and goals: the name, and the rest as text under the keys saveDraft reads. `amount` = balance, monthly limit, target. */
  val title: String? = null,
  val fields: Map<String, String> = emptyMap(),
  /** Worth having but not given, in words for the card. */
  val missing: List<String> = emptyList(),
) {
  /** An account, budget or goal: nothing moves from one place to another. */
  val isRecord get() = type in RECORDS
  val isInvestment get() = investmentId != null || create != null
  val open get() = status == "new"
}

fun EntryDraft.toJson(): JSONObject = JSONObject().put("id", id).put("type", type).put("amount", amount).put("date", date).putOpt("accountId", accountId).putOpt("accountName", accountName)
  .putOpt("toId", toId).putOpt("toName", toName).putOpt("investmentId", investmentId).putOpt("investmentName", investmentName).putOpt("units", units)
  .putOpt("categoryId", categoryId).putOpt("categoryName", categoryName).putOpt("merchant", merchant).putOpt("note", note).put("duplicate", duplicate).put("status", if (status == "saving") "new" else status)
  .putOpt("title", title).put("fields", JSONObject(fields)).put("missing", JSONArray(missing))
  .putOpt(
    "create",
    create?.let { c ->
      JSONObject().put("type", c.type).putOpt("institution", c.institution).putOpt("rate", c.rate).putOpt("maturity", c.maturity).putOpt("payout", c.payout)
        .putOpt("regular", c.regular).put("every", c.every).putOpt("next", c.next).putOpt("purity", c.purity).put("taxSaver", c.taxSaver)
        .put("payments", paymentsJson(c.payments)).putOpt("last", c.last).putOpt("maturityAmount", c.maturityAmount).put("info", infoJson(c.info)).put("payouts", paymentsJson(c.payouts)).putOpt("income", c.income?.let { i -> Details().apply { income = i }.toString() })
    },
  )

fun draftOf(j: JSONObject) = EntryDraft(
  j.optString("id"), j.optString("type"), j.optDouble("amount", 0.0), j.optLong("date"), j.text("accountId"), j.text("accountName"), j.text("toId"), j.text("toName"),
  j.text("investmentId"), j.text("investmentName"), if (j.has("units")) j.optDouble("units") else null, j.text("categoryId"), j.text("categoryName"), j.text("merchant"), j.text("note"),
  j.optBoolean("duplicate"), j.optString("status", "new"),
  j.optJSONObject("create")?.let { c ->
    fun num(k: String) = if (c.has(k)) c.optDouble(k) else null
    fun ms(k: String) = if (c.has(k)) c.optLong(k) else null
    NewInvestment(c.optString("type"), c.text("institution"), num("rate"), ms("maturity"), c.text("payout"), num("regular"), c.optInt("every", 1), ms("next"), c.text("purity"), c.optBoolean("taxSaver"),
      paymentsOf(c.optJSONArray("payments")), ms("last"), num("maturityAmount"), infoOf(c.optJSONArray("info")), paymentsOf(c.optJSONArray("payouts")), c.text("income")?.let { parseDetails(it).income })
  },
  j.text("title"), j.optJSONObject("fields")?.let { f -> f.keys().asSequence().associateWith { f.optString(it) } } ?: emptyMap(), j.optJSONArray("missing").strings(),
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

/**
 * Things worth having that the user hasn't given. The first time they're missing the AI is sent back to ask for all
 * of them at once; it says `asked` when it has (or the user said to skip), and the card then lists what's still open.
 */
private fun recommend(a: JSONObject, vararg wanted: Pair<String, Boolean>): List<String> {
  val missing = wanted.filter { it.second }.map { it.first }
  if (missing.isNotEmpty() && !a.optBoolean("asked") && a.optInt("corrects", 0) <= 0)
    throw ToolError("Recommended but not given: ${missing.joinToString(", ")}. Don't guess. Ask the user for these in ONE short question, saying they can skip, then call this again with asked=true")
  return missing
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
    missing = recommend(a, "what it was for (category)" to (type != "transfer" && category == null)),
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
    missing = recommend(a, (if (kind in IN) "account it went into" else "account paid from") to (account == null), "units or grams" to (units == null && usesUnits(inv.type) && kind in listOf("buy", "contribution", "sell"))),
  )
}

/** Held by name: an unnamed stock or fund means nothing later. */
private val NAMED = setOf("stock", "mutual_fund", "etf", "us_stock", "crypto", "reit", "invit")

/** Types the assistant can set up. Chits have their own rules (discounts, commission), so they stay with the form. */
val CREATABLE = INVESTMENT_TYPE_LABELS.keys - "chit"

suspend fun draftNewInvestment(db: Db, a: JSONObject, now: Long): EntryDraft {
  val type = a.optString("type").takeIf { it in CREATABLE } ?: throw ToolError("type must be one of ${CREATABLE.joinToString(", ")}. A chit fund is added on the Invest tab")
  fun day(k: String): Long? = a.text(k)?.let { parseDate(it) ?: throw ToolError("$k must look like 2026-12-16") }
  // The total is added up here: the AI only copies the rows.
  fun made(k: String) = a.optJSONArray(k).mapObjects { p ->
    val on = p.text("date")?.let { parseDate(it) } ?: throw ToolError("Each of the $k needs its date, like 2026-12-16")
    if (on > now) throw ToolError("$k are only the ones already made; a payment to come goes in next_date")
    Payment(on, amountOf(p), p.optDouble("units").takeIf { it.isFinite() && it > 0 && usesUnits(type) })
  }.sortedBy { it.date }.also { if (it.size > 400) throw ToolError("At most 400 $k") }
  val payments = made("payments")
  val payouts = made("payouts")
  val amount = if (payments.isEmpty()) amountOf(a) else Math.round(payments.sumOf { it.amount } * 100) / 100.0
  val start = day("start_date") ?: payments.firstOrNull()?.date ?: parseDate(toInputDate(now))!!
  if (start > now + 366 * 86_400_000L) throw ToolError("start_date is more than a year ahead")
  // The app works out the end date from a tenure, so the AI never does date sums.
  val months = a.optInt("tenure_months", 0); val days = a.optInt("tenure_days", 0)
  val maturity = if (!usesMaturity(type)) null else day("maturity_date") ?: if (months > 0 || days > 0) calendarOf(start).apply { add(Calendar.MONTH, months); add(Calendar.DAY_OF_MONTH, days) }.timeInMillis else null
  if (maturity != null && maturity <= start) throw ToolError("It can't mature on or before the day it starts")
  val rate = a.optDouble("interest_rate").takeIf { it.isFinite() && usesRate(type) }
  if (rate != null && (rate <= 0 || rate > 40)) throw ToolError("interest_rate is % a year, like 7.1")
  val payout = if (hasPayoutMode(type)) a.text("interest_paid")?.also { p -> if (PAYOUTS.none { it.value == p }) throw ToolError("interest_paid must be one of ${PAYOUTS.joinToString(", ") { it.value }}") } ?: "cumulative" else null
  val plan = scheduleOf(type)
  val every = a.optInt("regular_every_months", 1).let { e -> if (plan == null || e in plan.every) e else throw ToolError("regular_every_months must be one of ${plan.every.joinToString(", ")}") }
  val inAll = a.optInt("regular_payments_in_all", 0).takeIf { it in 1..1200 }
  val last = day("last_payment_date") ?: inAll?.let { addMonths(start, (it - 1) * every) }
  val regular = a.optDouble("regular_amount").takeIf { it.isFinite() && it > 0 && plan != null && (last == null || last >= now) } // over: nothing left to remind of
  val pays = a.amount("maturity_amount")?.takeIf { it > 0 && it < 1e12 && usesMaturity(type) }
  val info = a.optJSONArray("details").mapObjects { (it.text("label")?.trim()?.take(30) ?: "") to (it.text("value")?.trim()?.take(80) ?: "") }.filter { it.first.isNotEmpty() && it.second.isNotEmpty() }.distinctBy { it.first.lowercase() }.take(12)
  val next = if (regular == null) null else day("next_date") ?: calendarOf(start).apply { do add(Calendar.MONTH, every) while (timeInMillis <= now) }.timeInMillis
  val income = incomePlan(
    type, payout, incomePrincipal(amount, null, info), rate, start, maturity, now, a.amount("income_amount"), a.optInt("income_every_months", 0).takeIf { it in (incomeOf(type)?.every ?: emptyList()) }, day("next_income_date"),
  )
  val account = a.text("account")?.let { n -> pick("account", n, listAccounts(db)) { it.name } }
  val institution = a.text("institution")?.trim()?.take(60)
  if (a.text("name") == null && type in NAMED) throw ToolError("Required: the name of the ${INVESTMENT_TYPE_LABELS[type]}. Ask the user")
  val units = if (payments.isNotEmpty() && payments.all { it.units != null }) payments.sumOf { it.units!! } else a.optDouble("units").takeIf { it.isFinite() && it > 0 && usesUnits(type) }
  val name = a.text("name")?.trim()?.take(80) ?: listOfNotNull(institution, INVESTMENT_TYPE_LABELS[type]).joinToString(" ")
  val same = listInvestments(db).any { it.type == type && (it.name.equals(name, true) || kotlin.math.abs(it.investedAmount - amount) < 1) && kotlin.math.abs((it.startDate ?: start) - start) < 45 * 86_400_000L }
  return EntryDraft(
    UUID.randomUUID().toString(), "create", amount, start, account?.id, account?.name, investmentName = name, units = units,
    note = a.text("note")?.trim()?.take(300), duplicate = same,
    create = NewInvestment(type, institution, rate, maturity, payout, regular, every, next, if (hasPurity(type)) a.text("purity")?.takeIf { it in puritiesOf(type) } else null, taxSaverOf(type) != null && a.optBoolean("tax_saver"), payments, last.takeIf { regular != null }, pays, info, payouts, income),
    missing = recommend(
      a, "bank or company" to (institution == null && type !in NAMED && type !in listOf("gold", "silver", "real_estate", "other")), "interest rate" to (usesRate(type) && rate == null && officialRate(type) == null),
      "how long it runs" to (usesMaturity(type) && type !in listOf("ppf", "ssy", "lic", "ulip", "sgb") && maturity == null), "units or grams" to (usesUnits(type) && units == null), "account paid from" to (account == null && payments.isEmpty()),
    ),
  )
}

private fun plain(n: Double) = java.math.BigDecimal.valueOf(n).stripTrailingZeros().toPlainString()
private fun JSONObject.amount(k: String) = optDouble(k).takeIf { it.isFinite() }
private fun JSONObject.day(k: String) = if (!has(k) || isNull(k)) null else optInt(k).also { if (it !in 1..31) throw ToolError("$k is a day of the month, 1 to 31") }
private fun JSONObject.digits(k: String, ok: Regex, say: String) = text(k)?.trim()?.also { if (!ok.matches(it)) throw ToolError("$k $say") }

suspend fun draftAccount(db: Db, a: JSONObject, now: Long): EntryDraft {
  val type = a.optString("type").takeIf { it in ACCOUNT_TYPE_LABELS } ?: throw ToolError("Required: type, one of ${ACCOUNT_TYPE_LABELS.keys.joinToString(", ")}. Ask the user if unsure")
  val personal = isPersonal(type)
  val said = a.text("institution")?.trim()?.take(60)
  val institution = if (personal || type == "cash") null else matchBank(said)?.name ?: said
  val name = a.text("name")?.trim()?.take(60) ?: when {
    type == "cash" -> "Cash"
    said == null -> throw ToolError("Required: ${if (personal) "the person's name" else "which bank or company it is with"}. Ask the user")
    else -> "$said ${mapOf("bank" to "Savings", "credit_card" to "Card", "loan" to "Loan")[type] ?: ACCOUNT_TYPE_LABELS[type]}"
  }
  val card = isCardLike(type); val loan = type == "loan"; val bank = type == "bank" || type == "overdraft"
  val balance = a.amount("balance")?.also { if (kotlin.math.abs(it) >= 1e12) throw ToolError("balance is too large") }
  val last4 = if (personal || type == "cash") null else a.digits("last4", Regex("^\\d{3,4}$"), "is the last 3 or 4 digits")
  val cardLast4 = if (bank) a.digits("debit_card_last4", Regex("^\\d{4}$"), "is 4 digits") else null
  val limit = if (card) a.amount("credit_limit")?.takeIf { it > 0 } else null
  val statement = if (card) a.day("statement_day") else null
  val due = if (card || loan) a.day("due_day") else null
  val rate = if (loan) a.amount("interest_rate")?.also { if (it < 0 || it >= 100) throw ToolError("interest_rate is % a year, like 8.5") } else null
  val emi = if (loan) a.amount("emi")?.takeIf { it > 0 } else null
  // A printed balance is what the day ended with, so the account starts the day after; one from today just counts from now.
  val asOf = a.text("balance_date")?.let { parseDate(it) ?: throw ToolError("balance_date must look like 2026-12-16") }?.takeIf { balance != null }
    ?.let { calendarOf(it).apply { add(Calendar.DAY_OF_MONTH, 1) }.timeInMillis }?.takeIf { it <= now }
  val fields = buildMap {
    put("type", type)
    institution?.let { put("institution", it) }; last4?.let { put("last4", it) }; cardLast4?.let { put("card_last4", it) }
    limit?.let { put("limit", plain(it)) }; statement?.let { put("statement_day", "$it") }; due?.let { put("due_day", "$it") }
    rate?.let { put("rate", plain(it)) }; emi?.let { put("emi", plain(it)) }
    asOf?.let { put("since", "$it") }
    if (card || bank) networkById(a.text("network")?.lowercase())?.let { put("network", it.id) }
  }
  val same = listAccounts(db).any { it.name.equals(name, true) || (last4 != null && it.type == type && it.last4 == last4) }
  return EntryDraft(
    UUID.randomUUID().toString(), "account", balance ?: 0.0, now, null, null, note = a.text("note")?.trim()?.take(300), duplicate = same, title = name, fields = fields,
    missing = recommend(
      a, (if (isLiability(type) || type == "lent") "amount owed now" else "balance now") to (balance == null), "last 4 digits (to match bank SMS)" to ((bank || card) && last4 == null),
      "credit limit" to (card && limit == null), "statement day" to (card && statement == null), "payment due day" to (card && due == null), "interest rate" to (loan && rate == null), "EMI and its day" to (loan && (emi == null || due == null)),
    ),
  )
}

suspend fun draftBudget(db: Db, a: JSONObject, now: Long): EntryDraft {
  val overall = a.optBoolean("overall")
  val cats = listCategories(db).filter { it.kind == "expense" }
  val cat = if (overall) null else pick("expense category", a.text("category") ?: throw ToolError("Required: which category, or overall=true for all spending. Ask the user"), cats) { it.name }
  val amount = amountOf(a)
  val old = listBudgets(db).find { it.categoryId == cat?.id }
  return EntryDraft(
    UUID.randomUUID().toString(), "budget", amount, now, null, null, categoryId = cat?.id, categoryName = cat?.name, title = cat?.name ?: "All spending",
    fields = if (old == null) emptyMap() else mapOf("budget_id" to old.id, "was" to plain(old.amount)),
  )
}

suspend fun draftGoal(db: Db, a: JSONObject, now: Long): EntryDraft {
  val name = a.text("name")?.trim()?.take(60) ?: throw ToolError("Required: what the goal is for. Ask the user")
  val target = amountOf(a)
  val by = a.text("target_date")?.let { parseDate(it) ?: throw ToolError("target_date must look like 2027-12-31") }
  if (by != null && by <= now) throw ToolError("target_date is in the past")
  val account = a.text("saved_in_account")?.let { n -> pick("account", n, listAccounts(db)) { it.name } }
  val saved = if (account != null) null else a.amount("saved_so_far")?.also { if (it < 0 || it >= 1e12) throw ToolError("saved_so_far must be zero or more") }
  return EntryDraft(
    UUID.randomUUID().toString(), "goal", target, now, account?.id, account?.name, note = a.text("note")?.trim()?.take(300), title = name,
    duplicate = db.first("SELECT 1 FROM goals WHERE deleted = 0 AND lower(name) = lower(?)", listOf(name)) != null,
    fields = buildMap { by?.let { put("by", "$it") }; saved?.let { put("saved", plain(it)) } },
    missing = recommend(a, "by when" to (by == null), "saved so far, or the account you save in" to (account == null && saved == null)),
  )
}

/** What a kept-and-compounded deposit should be worth on the day it matures, or null when that isn't known. */
fun EntryDraft.atMaturity(): Double? {
  val c = create ?: return null
  if (!isFdLike(c.type) || c.payout != "cumulative" || c.rate == null || c.maturity == null) return null
  return fdAccruedValue(amount, c.rate, date, c.maturity, c.maturity)
}

/** Money goes from → to, as the card shows it. Null = outside the app (a shop, an employer, or not recorded). */
val EntryDraft.route: Pair<String?, String?>
  get() = when {
    isRecord -> null to null
    isInvestment -> if (type in IN) investmentName to accountName else accountName to investmentName
    type == "income" -> merchant to accountName
    type == "transfer" -> accountName to toName
    else -> accountName to merchant
  }

/** Write the draft as a normal entry. Throws with a plain reason if its account or investment has gone since. */
suspend fun saveDraft(db: Db, d: EntryDraft) {
  if (d.accountId != null && getAccount(db, d.accountId) == null) throw Exception("${d.accountName} was deleted")
  val f = d.fields
  when (d.type) {
    "account" -> return save(
      db,
      Account(
        id = d.id, name = d.title ?: "Account", type = f.getValue("type"), institution = f["institution"], last4 = f["last4"], cardLast4 = f["card_last4"], openingBalance = d.amount,
        creditLimit = f["limit"]?.toDoubleOrNull(), billingDay = f["statement_day"]?.toIntOrNull(), dueDay = f["due_day"]?.toIntOrNull(), interestRate = f["rate"]?.toDoubleOrNull(),
        emi = f["emi"]?.toDoubleOrNull(), network = f["network"], notes = d.note, openingDate = f["since"]?.toLongOrNull(),
      ),
    ).let {}
    "budget" -> {
      // One budget per category: change the one that's there, also if it was added after this was prepared.
      val id = listBudgets(db).find { it.categoryId == d.categoryId }?.id
      if (id != null && id != f["budget_id"] && id != d.id) throw Exception("${d.title} already has a budget")
      return save(db, Budget(id = id ?: d.id, categoryId = d.categoryId, amount = d.amount)).let {}
    }
    "goal" -> return save(
      db, Goal(id = d.id, name = d.title ?: "Goal", target = d.amount, targetDate = f["by"]?.toLongOrNull(), accountId = d.accountId, saved = f["saved"]?.toDoubleOrNull() ?: 0.0, notes = d.note),
    ).let {}
  }
  if (d.create != null) {
    val c = d.create
    // As the investment form saves a new one: the holding, then its opening amount as the first entry.
    save(
      db,
      Investment(
        id = d.id, type = c.type, name = d.investmentName ?: c.type, institution = c.institution, investedAmount = d.amount, currentValue = d.amount, quantity = d.units,
        interestRate = c.rate, startDate = d.date, maturityDate = c.maturity, notes = d.note,
        details = Details().apply {
          payout = c.payout
          schedule = if (c.regular != null && c.next != null) Schedule(c.regular, c.every, c.next, c.last) else null
          income = c.income
          maturityAmount = c.maturityAmount
          info = c.info
          purity = c.purity
          if (taxSaverOf(c.type) != null) taxSaver = c.taxSaver
        }.toString(),
      ),
    )
    saveOpening(db, getInvestment(db, d.id)!!, c.payments, Payment(d.date, d.amount, d.units), d.accountId, c.payouts)
    return
  }
  if (d.investmentId != null) {
    val inv: Investment = getInvestment(db, d.investmentId) ?: throw Exception("${d.investmentName} was deleted")
    saveEntry(db, inv, EntryInput(id = d.id, kind = d.type, date = d.date, amount = d.amount, units = d.units, note = d.note, accountId = d.accountId))
    return
  }
  if (d.toId != null && getAccount(db, d.toId) == null) throw Exception("${d.toName} was deleted")
  save(db, Transaction(id = d.id, type = d.type, amount = d.amount, accountId = d.accountId ?: throw Exception("No account"), toAccountId = d.toId, categoryId = d.categoryId, date = d.date, merchant = d.merchant, note = d.note))
}

/** A new investment's first entries: each payment its papers list, or the whole amount at once. Ids follow the investment's, so saving twice writes them once. */
suspend fun saveOpening(db: Db, inv: Investment, payments: List<Payment>, whole: Payment, accountId: String?, payouts: List<Payment> = emptyList()) {
  // Payments listed without their units share what the total leaves, by amount.
  val loose = payments.filter { it.units == null }.sumOf { it.amount }
  val left = (whole.units ?: 0.0) - payments.sumOf { it.units ?: 0.0 }
  fun unitsOf(p: Payment) = p.units ?: if (loose > 0 && left > 0) left * p.amount / loose else null
  payments.map { it.copy(units = unitsOf(it)) }.ifEmpty { listOf(whole) }.forEachIndexed { i, p ->
    saveEntry(db, inv, EntryInput(id = "${inv.id}-${i + 1}", kind = defaultInflowKind(inv.type), date = p.date, amount = p.amount, units = p.units, note = if (payments.isEmpty()) "Opening amount" else null, accountId = accountId))
  }
  payouts.forEachIndexed { i, p -> saveEntry(db, inv, EntryInput(id = "${inv.id}-p${i + 1}", kind = payoutKind(inv.type), date = p.date, amount = p.amount, units = null, note = null, accountId = null)) }
}

suspend fun undoDraft(db: Db, d: EntryDraft) {
  when (d.type) {
    "account" -> return softDelete(db, "accounts", d.id)
    "goal" -> return softDelete(db, "goals", d.id)
    "budget" -> {
      val old = d.fields["budget_id"] ?: return softDelete(db, "budgets", d.id)
      save(db, Budget(id = old, categoryId = d.categoryId, amount = d.fields.getValue("was").toDouble()))
      return
    }
  }
  if (d.create != null) {
    listInvestmentEntries(db, d.id).forEach { deleteEntry(db, it) } // takes their transactions in the account with them
    softDelete(db, "investments", d.id)
  } else if (d.investmentId != null) getInvestmentEntry(db, d.id)?.let { deleteEntry(db, it) } else softDelete(db, "transactions", d.id)
}
