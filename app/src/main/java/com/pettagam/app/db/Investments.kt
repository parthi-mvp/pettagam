package com.pettagam.app.db

import com.pettagam.app.lib.rateBook
import com.pettagam.app.lib.payoutKind
import com.pettagam.app.lib.incomePrincipal
import com.pettagam.app.lib.incomePlan
import com.pettagam.app.lib.isInsurance
import com.pettagam.app.lib.CashFlow
import com.pettagam.app.lib.Flow
import com.pettagam.app.lib.Holding
import com.pettagam.app.lib.LivePrice
import com.pettagam.app.lib.compoundingFor
import com.pettagam.app.lib.holding
import com.pettagam.app.lib.parseDetails
import com.pettagam.app.lib.usesUnits
import com.pettagam.app.lib.xirr
import java.util.UUID
import kotlin.math.abs

/**
 * Investments and the money behind them. An investment's invested amount, units and value are always
 * worked out from its entries (lib/Holding.kt), never edited in place. An entry can name the
 * account the money came from or went into; it then has a transaction in that account:
 *  - buy / SIP:            a transfer from the account to the investment (not spending)
 *  - sell / payout:        a transfer from the investment into the account (not income)
 *  - dividend / interest:  income, "Interest & Dividends"
 * The transaction's other side is the investment's id, which matches no account, so only the real
 * account's balance moves. Its source is "investment"; edit it from the investment, not the entry list.
 */

private fun r2(n: Double) = Math.round(n * 100) / 100.0
private val OUT_KINDS = listOf("buy", "contribution")
private val INCOME_KINDS = listOf("dividend", "interest")

private fun keepsUnits(inv: Investment) = inv.type == "reit" || inv.type == "invit"

private fun InvestmentEntry.flow() = Flow(kind, date, amount, units)

fun holdingOf(inv: Investment, entries: List<InvestmentEntry>, now: Long = System.currentTimeMillis()): Holding {
  val link = parseDetails(inv)
  val price = link.livePrice
  val at = link.livePriceAt
  return holding(
    entries.map { it.flow() },
    units = usesUnits(inv.type),
    rate = inv.interestRate,
    compounding = compoundingFor(inv),
    maturity = inv.maturityDate,
    book = rateBook(inv.type, inv.interestRate, link.rateFrom),
    payoutKeepsUnits = keepsUnits(inv),
    live = if (price != null && price != 0.0 && at != null && at != 0L) LivePrice(price, at) else null,
    now = now,
  )
}

/** Write an investment's invested amount, units and value from its entries. */
suspend fun recomputeInvested(db: Db, investmentId: String) {
  val inv = getInvestment(db, investmentId) ?: return
  val entries = listInvestmentEntries(db, investmentId)
  if (inv.type == "chit") {
    // A chit prize isn't a withdrawal of what you put in: invested = installments paid. Once prized the
    // pot has been paid out, so the chit itself holds nothing; what you still owe is counted in net worth.
    val paid = entries.filter { it.kind == "buy" || it.kind == "contribution" }.sumOf { it.amount }
    val prized = entries.any { it.kind == "payout" } || parseDetails(inv).wonMonth != null
    save(db, inv.copy(investedAmount = paid, currentValue = if (prized) 0.0 else paid))
    return
  }
  val h = holdingOf(inv, entries)
  save(
    db,
    inv.copy(
      investedAmount = r2(h.invested),
      // Interest estimates to the rupee, so a day's growth doesn't rewrite it every few minutes.
      currentValue = if (h.basis == "rate") Math.round(h.value).toDouble() else r2(h.value),
      quantity = h.units ?: inv.quantity,
    ),
  )
}

data class EntryInput(
  val id: String? = null,
  /** "buy" | "sell" | "contribution" | "dividend" | "interest" | "payout" | "valuation" */
  val kind: String,
  val date: Long,
  val amount: Double,
  val units: Double?,
  val note: String?,
  /** Paid from / received in; null = not recorded in an account. */
  val accountId: String?,
)

/** The account-side transaction for an entry, merged over an existing one (an imported SMS keeps its hash and details). */
private fun txnFor(id: String, inv: Investment, e: EntryInput, existing: Transaction?): Transaction {
  val base = Transaction(
    id = id,
    amount = e.amount,
    date = e.date,
    merchant = existing?.merchant ?: inv.name,
    note = e.note ?: existing?.note,
    source = if (existing?.source == "sms" || existing?.smsHash != null) "sms" else "investment",
    smsHash = existing?.smsHash,
    tags = existing?.tags,
    via = existing?.via,
    type = "transfer",
    accountId = "",
  )
  if (e.kind in INCOME_KINDS) return base.copy(type = "income", accountId = e.accountId!!, toAccountId = inv.id, categoryId = seedCategoryId("Interest & Dividends"))
  if (e.kind in OUT_KINDS) return base.copy(type = "transfer", accountId = e.accountId!!, toAccountId = inv.id, categoryId = null)
  return base.copy(type = "transfer", accountId = inv.id, toAccountId = e.accountId!!, categoryId = null)
}

/**
 * Money back that doesn't say how many units went. Null: all of them. Clearly less than the whole is worth at the live
 * price: that part, worked out once here, because tomorrow's price would give another answer.
 */
private suspend fun unitsPaidOut(db: Db, inv: Investment, e: EntryInput): Double? {
  if (!usesUnits(inv.type) || keepsUnits(inv)) return null
  val price = parseDetails(inv).livePrice?.takeIf { it > 0 } ?: return null
  val held = holdingOf(inv, listInvestmentEntries(db, inv.id).filter { it.id != e.id }).units ?: return null
  return if (e.amount < 0.8 * held * price) e.amount / price else null
}

/** Add or change an entry, keep its account transaction in step, and update the investment. */
suspend fun saveEntry(db: Db, inv: Investment, entry: EntryInput, linkTxn: String? = null): String {
  val e = if (entry.kind == "payout" && entry.units == null) entry.copy(units = unitsPaidOut(db, inv, entry)) else entry
  val id = e.id ?: UUID.randomUUID().toString()
  val prev = if (e.id != null) getInvestmentEntry(db, e.id) else null
  val txnId = linkTxn ?: prev?.txnId
  val withAccount = !e.accountId.isNullOrEmpty() && e.kind != "valuation"
  val tid = if (withAccount) txnId ?: "inv-$id" else null
  if (tid != null) {
    val existing = getTransaction(db, tid)
    save(db, txnFor(tid, inv, e, existing))
  } else if (txnId != null) unlinkTxn(db, txnId)
  save(
    db,
    InvestmentEntry(
      id = id,
      investmentId = inv.id,
      kind = e.kind,
      date = e.date,
      amount = e.amount,
      units = e.units,
      note = e.note,
      accountId = if (withAccount) e.accountId else null,
      txnId = tid,
    ),
  )
  recomputeInvested(db, inv.id)
  return id
}

/**
 * An entry's transaction, no longer an investment's. One we created goes; an imported bank SMS stays
 * (the money did move), back to a plain expense or income, so it's never imported twice.
 */
private suspend fun unlinkTxn(db: Db, txnId: String) {
  val t = getTransaction(db, txnId) ?: return
  if (t.smsHash.isNullOrEmpty()) return softDelete(db, "transactions", txnId)
  val intoAccount = getAccount(db, t.toAccountId ?: "")
  save(
    db,
    t.copy(
      type = if (t.type == "income" || intoAccount != null) "income" else "expense",
      accountId = intoAccount?.id ?: t.accountId,
      toAccountId = null,
      categoryId = null,
      source = "sms",
    ),
  )
}

suspend fun deleteEntry(db: Db, entry: InvestmentEntry) {
  entry.txnId?.takeIf { it.isNotEmpty() }?.let { unlinkTxn(db, it) }
  softDelete(db, "investment_entries", entry.id)
  recomputeInvested(db, entry.investmentId)
}

/**
 * "This is an investment": turn an existing transaction (say, a SIP debit from bank SMS) into an entry
 * of `inv`. The transaction stays (same id, so its SMS is never imported again), now a transfer.
 */
suspend fun linkTransaction(db: Db, txnId: String, inv: Investment, kind: String, units: Double?) {
  val t = getTransaction(db, txnId) ?: return
  // The account the money moved in: for money coming back (sell, payout, income) it's the receiving one.
  val to = t.toAccountId
  val accountId = if (!to.isNullOrEmpty() && getAccount(db, to) != null) to else t.accountId
  saveEntry(db, inv, EntryInput(kind = kind, date = t.date, amount = t.amount, units = units, note = t.note, accountId = accountId), txnId)
}

/**
 * Regular income that has come. If the bank's credit is already here (imported from SMS or a statement) that one is linked,
 * so it isn't counted twice; otherwise it's only noted on the investment. Returns whether it was linked.
 * shortcut: matches the full amount only; one paid after TDS has to be linked by hand.
 */
suspend fun recordIncome(db: Db, inv: Investment, due: Long, amount: Double): Boolean {
  val credit = db.all(
    "SELECT id FROM transactions WHERE deleted = 0 AND type = 'income' AND ABS(amount - ?) < 1 AND date BETWEEN ? AND ? AND id NOT IN (SELECT txn_id FROM investment_entries WHERE deleted = 0 AND txn_id IS NOT NULL)",
    listOf(amount, due - 3 * 86_400_000L, due + 10 * 86_400_000L),
  ).singleOrNull()?.str("id")
  if (credit != null) linkTransaction(db, credit, inv, payoutKind(inv.type), null)
  else saveEntry(db, inv, EntryInput(id = "${inv.id}-i$due", kind = payoutKind(inv.type), date = due, amount = amount, units = null, note = null, accountId = null))
  return credit != null
}

/** The investment entry a transaction belongs to, if any. */
suspend fun entryForTxn(db: Db, txnId: String): InvestmentEntry? =
  db.first("SELECT * FROM investment_entries WHERE deleted = 0 AND txn_id = ?", listOf(txnId))?.let(::investmentEntryOf)

/** Delete an investment with its entries. Account transactions stay (the money did move), as plain transfers. */
suspend fun deleteInvestment(db: Db, inv: Investment) {
  softDelete(db, "investments", inv.id)
}

/**
 * Bring every investment's value up to date: interest estimates grow by the day, prices change.
 * Once per install, a value typed in earlier (before values came from entries) is kept as a valuation.
 */
suspend fun refreshInvestments(db: Db) {
  val keep = getSetting(db, "inv_values_v1") == null
  for (old in listInvestments(db)) {
    if (old.type == "chit") continue
    // One that always pays out (post office MIS, SCSS, a bond) gets its plan by itself, from its next payment on.
    val d = parseDetails(old)
    val plan = if (d.income != null) null else incomePlan(old.type, d.payout, incomePrincipal(old.investedAmount, old.quantity, d.info), old.interestRate, old.startDate?.takeIf { it != 0L }, old.maturityDate, System.currentTimeMillis())
    val inv = if (plan == null) old else old.copy(details = d.apply { income = plan }.toString()).also { save(db, it, silent = true) }
    if (keep) {
      val entries = listInvestmentEntries(db, inv.id)
      val h = holdingOf(inv, entries)
      if (entries.none { it.kind == "valuation" } && h.basis != "rate" && abs(h.value - inv.currentValue) >= 1) {
        save(
          db,
          InvestmentEntry(
            investmentId = inv.id,
            kind = "valuation",
            date = inv.updatedAt,
            amount = inv.currentValue,
            units = if (usesUnits(inv.type)) h.units ?: inv.quantity else null,
            note = null,
          ),
        )
      }
    }
    recomputeInvested(db, inv.id)
  }
  if (keep) setSetting(db, "inv_values_v1", "1")
  emitChange("investments")
}

private const val MIN_XIRR_DAYS = 180

/** A policy is shown at the premiums paid, which isn't what it would fetch: no return can be given until a value is entered, or its units are. */
fun hasKnownValue(type: String, entries: List<InvestmentEntry>) = !isInsurance(type) || entries.any { it.kind == "valuation" || (type == "ulip" && (it.units ?: 0.0) > 0) }

/** Annualised return (XIRR) from the entries and today's value; null under ~6 months of history (too noisy). */
fun returnOf(entries: List<InvestmentEntry>, value: Double, now: Long = System.currentTimeMillis()): Double? {
  val flows = entries.flatMap { e ->
    when (e.kind) {
      "buy", "contribution" -> listOf(CashFlow(-e.amount, e.date))
      "valuation" -> emptyList()
      else -> listOf(CashFlow(e.amount, e.date))
    }
  }
  return xirr(flows + CashFlow(value, now), MIN_XIRR_DAYS)
}
