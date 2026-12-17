package com.pettagam.app.reports

import com.pettagam.app.db.Db
import com.pettagam.app.db.INVESTMENT_TYPE_LABELS
import com.pettagam.app.db.Investment
import com.pettagam.app.db.Row
import com.pettagam.app.db.accountBalances
import com.pettagam.app.sms.isCardPayment
import com.pettagam.app.statement.isBillPayment
import com.pettagam.app.db.dbl
import com.pettagam.app.db.int
import com.pettagam.app.db.isCardLike
import com.pettagam.app.db.isLiability
import com.pettagam.app.db.listAccounts
import com.pettagam.app.db.listInvestments
import com.pettagam.app.db.long
import com.pettagam.app.db.str
import com.pettagam.app.lib.CashEntry
import com.pettagam.app.lib.ChitSummary
import com.pettagam.app.lib.Cycle
import com.pettagam.app.lib.calendarOf
import com.pettagam.app.lib.cardCycles
import com.pettagam.app.lib.chitPlan
import com.pettagam.app.lib.chitSummary
import com.pettagam.app.lib.MONTHS_SHORT
import com.pettagam.app.lib.money
import com.pettagam.app.lib.monthLabel
import com.pettagam.app.lib.monthRange
import com.pettagam.app.lib.parseDetails
import com.pettagam.app.lib.parseTags
import com.pettagam.app.lib.toFixed
import java.util.Calendar

data class CategorySlice(val id: String?, val name: String, val color: String, val icon: String?, val total: Double)
data class MonthPoint(val label: String, val start: Long, val income: Double, val expense: Double)

private fun sliceOf(r: Row) = CategorySlice(r.str("id"), r.str("name") ?: "Uncategorised", r.str("color") ?: "#8E8E93", r.str("icon"), r.dbl("total") ?: 0.0)

/** kind: "expense" | "income". `accountId`: on that account only. */
suspend fun categoryBreakdown(db: Db, from: Long, to: Long, kind: String = "expense", accountId: String? = null): List<CategorySlice> = db.all(
  """SELECT t.category_id AS id, COALESCE(c.name, 'Uncategorised') AS name, COALESCE(c.color, '#8E8E93') AS color, c.icon AS icon,
            SUM(t.amount) AS total
     FROM transactions t LEFT JOIN categories c ON c.id = t.category_id
     WHERE t.deleted = 0 AND t.type = ? AND t.date >= ? AND t.date < ? AND (? IS NULL OR t.account_id = ?)
     GROUP BY t.category_id ORDER BY total DESC""",
  listOf(kind, from, to, accountId, accountId),
).map(::sliceOf)

data class PaymentMethod(val via: String?, val total: Double, val count: Int)

/** Spending in a period by how it was paid (UPI, card, bank transfer…); via null = not recorded (hand-made entries). */
suspend fun paymentMethods(db: Db, from: Long, to: Long): List<PaymentMethod> = db.all(
  """SELECT via, SUM(amount) AS total, COUNT(*) AS count FROM transactions
     WHERE deleted = 0 AND type = 'expense' AND date >= ? AND date < ?
     GROUP BY via ORDER BY total DESC""",
  listOf(from, to),
).map { PaymentMethod(it.str("via"), it.dbl("total") ?: 0.0, it.int("count") ?: 0) }

data class SpendPace(
  /** Days in this month, and today's 0-based index in it. */
  val days: Int,
  val today: Int,
  /** Running total of spending, day by day: this month up to today, last month in full. */
  val current: List<Double>,
  val previous: List<Double>,
  val previousLabel: String,
)

/** Expense per day of a month, as a running total (index 0 = the 1st). */
private suspend fun runningSpend(db: Db, start: Long, end: Long, upto: Int): List<Double> {
  val rows = db.all(
    """SELECT CAST((date - ?) / 86400000 AS INTEGER) AS d, SUM(amount) AS total FROM transactions
     WHERE deleted = 0 AND type = 'expense' AND date >= ? AND date < ? GROUP BY d""",
    listOf(start, start, end),
  )
  val perDay = DoubleArray(upto)
  for (r in rows) {
    val d = r.int("d") ?: continue
    if (d in 0 until upto) perDay[d] += r.dbl("total") ?: 0.0
  }
  var sum = 0.0
  return perDay.map { sum += it; sum }
}

private fun daysIn(c: Calendar) = c.getActualMaximum(Calendar.DAY_OF_MONTH)

/** This month's spending pace against last month's, for the Home chart. */
suspend fun spendPace(db: Db, now: Long = System.currentTimeMillis()): SpendPace {
  val cur = monthRange(0, now)
  val prev = monthRange(-1, now)
  val days = daysIn(calendarOf(cur.start))
  val prevDays = daysIn(calendarOf(prev.start))
  val today = calendarOf(now).get(Calendar.DAY_OF_MONTH) - 1
  val current = runningSpend(db, cur.start, cur.end, today + 1)
  val previous = runningSpend(db, prev.start, prev.end, prevDays)
  return SpendPace(days, today, current, previous, MONTHS_SHORT[calendarOf(prev.start).get(Calendar.MONTH)])
}

/** Money in and out per month for `months` months ending with the month of `base` (oldest first). */
suspend fun monthlyTrend(db: Db, months: Int = 6, base: Long = System.currentTimeMillis()): List<MonthPoint> {
  val out = mutableListOf<MonthPoint>()
  for (i in months - 1 downTo 0) {
    val (start, end) = monthRange(-i, base)
    val r = db.first(
      """SELECT COALESCE(SUM(CASE WHEN type='income' THEN amount END),0) AS income,
              COALESCE(SUM(CASE WHEN type='expense' THEN amount END),0) AS expense
       FROM transactions WHERE deleted = 0 AND date >= ? AND date < ?""",
      listOf(start, end),
    )
    out += MonthPoint(monthLabel(start), start, r?.dbl("income") ?: 0.0, r?.dbl("expense") ?: 0.0)
  }
  return out
}

data class TopMerchant(val merchant: String, val total: Double, val count: Int)

suspend fun topMerchants(db: Db, from: Long, to: Long, limit: Int = 5): List<TopMerchant> = db.all(
  """SELECT merchant, SUM(amount) AS total, COUNT(*) AS count FROM transactions
     WHERE deleted = 0 AND type = 'expense' AND merchant IS NOT NULL AND date >= ? AND date < ?
     GROUP BY LOWER(merchant) ORDER BY total DESC LIMIT ?""",
  listOf(from, to, limit),
).map { TopMerchant(it.str("merchant") ?: "", it.dbl("total") ?: 0.0, it.int("count") ?: 0) }

data class ChitStatus(val id: String, val name: String, val summary: ChitSummary)
data class CardDue(val id: String, val name: String, val last4: String?, val due: Double, val limit: Double?, val billingDay: Int?, val dueDay: Int?)
data class EmiDue(val id: String, val name: String, val emi: Double?, val dueDay: Int, val outstanding: Double)
data class Allocation(val type: String, val label: String, val value: Double, val invested: Double, val count: Int)

data class NetWorth(
  /** bank + cash + wallet */
  val bank: Double,
  val creditCardDue: Double,
  val loans: Double,
  val investments: Double,
  val invested: Double,
  val net: Double,
  /** bank + cash + wallet accounts */
  val bankCount: Int,
  /** installments still owed on chits you've already won */
  val chitDues: Double,
  val chits: List<ChitStatus>,
  val cards: List<CardDue>,
  /** Loans with an EMI day: the next EMI. */
  val emis: List<EmiDue>,
  val allocation: List<Allocation>,
)

suspend fun netWorth(db: Db): NetWorth {
  val accounts = listAccounts(db)
  val balances = accountBalances(db)
  val investments = listInvestments(db)
  var bank = 0.0
  var bankCount = 0
  var creditCardDue = 0.0
  var loans = 0.0
  val cards = mutableListOf<CardDue>()
  val emis = mutableListOf<EmiDue>()
  for (a in accounts) {
    val b = balances[a.id] ?: 0.0
    if (isCardLike(a.type)) {
      creditCardDue += b
      cards += CardDue(a.id, a.name, a.last4, b, a.creditLimit, a.billingDay, a.dueDay)
    } else if (a.type == "loan" || a.type == "borrowed") {
      loans += b
      val dueDay = a.dueDay
      if (a.type == "loan" && dueDay != null && dueDay != 0 && b > 0.5) emis += EmiDue(a.id, a.name, a.emi, dueDay, b)
    } else if (!isLiability(a.type)) {
      bank += b
      bankCount++
    }
  }
  data class Sum(var value: Double = 0.0, var invested: Double = 0.0, var count: Int = 0)
  val byType = LinkedHashMap<String, Sum>()
  var inv = 0.0
  var invested = 0.0
  for (i in investments) {
    inv += i.currentValue
    invested += if (i.type == "chit") i.currentValue else i.investedAmount // a won chit holds nothing: not a loss
    val cur = byType.getOrPut(i.type) { Sum() }
    cur.value += i.currentValue
    cur.invested += i.investedAmount
    cur.count++
  }
  val chits = chitStatuses(db, investments)
  val chitDues = chits.sumOf { if (it.summary.prized) it.summary.remainingDues else 0.0 }
  // Chits have no market "gain"; their result is shown on the chit screen, so don't show a fake loss here.
  byType["chit"]?.let { it.invested = it.value }
  val allocation = byType.entries
    .map { (type, v) -> Allocation(type, INVESTMENT_TYPE_LABELS[type] ?: type, v.value, v.invested, v.count) }
    .sortedByDescending { it.value }
  return NetWorth(
    bank = bank,
    bankCount = bankCount,
    creditCardDue = creditCardDue,
    loans = loans,
    investments = inv,
    invested = invested,
    net = bank + inv - creditCardDue - loans - chitDues,
    chitDues = chitDues,
    chits = chits,
    cards = cards,
    emis = emis,
    allocation = allocation,
  )
}

/** Live status of every chit (paid, dividends, dues, next installment) from its entries. */
suspend fun chitStatuses(db: Db, investments: List<Investment>): List<ChitStatus> {
  val chits = investments.filter { it.type == "chit" }
  if (chits.isEmpty()) return emptyList()
  val entries = db.all(
    """SELECT investment_id, kind, amount, date, units FROM investment_entries
     WHERE deleted = 0 AND investment_id IN (${chits.joinToString(", ") { "?" }})""",
    chits.map { it.id },
  )
  return chits.mapNotNull { inv ->
    val plan = chitPlan(parseDetails(inv)) ?: return@mapNotNull null
    val own = entries.filter { it.str("investment_id") == inv.id }
      .map { CashEntry(it.str("kind") ?: "", it.dbl("amount") ?: 0.0, it.long("date") ?: 0L, it.dbl("units")) }
    ChitStatus(inv.id, inv.name, chitSummary(plan, own, inv.startDate))
  }
}

/** Plain-language observations for the Reports screen. */
suspend fun insights(db: Db): List<String> {
  val out = mutableListOf<String>()
  val cur = monthRange(0)
  val prev = monthRange(-1)
  val curCats = categoryBreakdown(db, cur.start, cur.end)
  val prevCats = categoryBreakdown(db, prev.start, prev.end)
  val trend = monthlyTrend(db, 3)
  val nw = netWorth(db)
  val thisMonth = trend[trend.size - 1]
  val lastMonth = trend[trend.size - 2]

  // Pace projection for the current month.
  val now = calendarOf(System.currentTimeMillis())
  val day = now.get(Calendar.DAY_OF_MONTH)
  val daysInMonth = daysIn(now)
  if (thisMonth.expense > 0 && day < daysInMonth) {
    val projected = thisMonth.expense / day * daysInMonth
    out += "At this pace you'll spend about ${money(projected)} this month (last month: ${money(lastMonth.expense)})."
  }
  if (thisMonth.income > 0) {
    val rate = (thisMonth.income - thisMonth.expense) / thisMonth.income * 100
    out += "Savings rate this month: ${toFixed(rate, 0)}% of income.${if (rate < 20) " Aim for 20%+." else ""}"
  }
  val prevMap = prevCats.associate { it.name to it.total }
  for (c in curCats.take(5)) {
    val p = prevMap[c.name] ?: 0.0
    if (p > 0 && c.total > p * 1.25 && c.total - p > 500) {
      out += "${c.name} is up ${toFixed((c.total - p) / p * 100, 0)}% vs last month (${money(c.total)} vs ${money(p)})."
    }
  }
  for (card in nw.cards) {
    if (card.limit != null && card.limit > 0) {
      val u = card.due / card.limit * 100
      if (u > 30) out += "${card.name} utilisation is ${toFixed(u, 0)}%. Keeping it under 30% helps your credit score."
    }
  }
  if (nw.investments > 0 && nw.invested > 0) {
    val g = (nw.investments - nw.invested) / nw.invested * 100
    out += "Investments: ${money(nw.investments)} on ${money(nw.invested)} invested (${if (g >= 0) "+" else ""}${toFixed(g, 1)}%)."
  }
  if (out.isEmpty()) out += "Add a few transactions or import SMS to see insights here."
  return out
}

/** Every entry in [from, to), newest first, as plain rows for CSV / PDF export (reports/Statement.kt). */
suspend fun exportRows(db: Db, from: Long, to: Long): List<ExportRow> = db.all(
  """SELECT date(t.date/1000,'unixepoch','localtime') AS date, t.type, t.amount, a.name AS account,
            ta.name AS to_account, c.name AS category, t.merchant, t.note, t.via, t.tags
     FROM transactions t LEFT JOIN accounts a ON a.id=t.account_id LEFT JOIN accounts ta ON ta.id=t.to_account_id
     LEFT JOIN categories c ON c.id=t.category_id WHERE t.deleted=0 AND t.date >= ? AND t.date < ? ORDER BY t.date DESC""",
  listOf(from, to),
).map {
  ExportRow(
    date = it.str("date") ?: "", type = it.str("type") ?: "expense", amount = it.dbl("amount") ?: 0.0, account = it.str("account"),
    toAccount = it.str("to_account"), category = it.str("category"), merchant = it.str("merchant"), note = it.str("note"), via = it.str("via"),
    tags = parseTags(it.str("tags")).joinToString("; "),
  )
}

/** Subscriptions, rent, EMIs and bills: steady payments to one merchant over the last 13 months. Each carries its category's colour and icon. */
suspend fun recurringPayments(db: Db, now: Long = System.currentTimeMillis()): List<Recurring> {
  val rows = db.all(
    """SELECT t.merchant AS merchant, t.amount AS amount, t.date AS date, c.name AS category, c.color AS color, c.icon AS icon
     FROM transactions t LEFT JOIN categories c ON c.id = t.category_id
     WHERE t.deleted = 0 AND t.type = 'expense' AND t.merchant IS NOT NULL AND t.date >= ?""",
    listOf(monthRange(-12, now).start),
  )
  val look = rows.associate { (it.str("merchant") ?: "").trim().lowercase() to (it.str("color") to it.str("icon")) }
  val payments = rows.map { Payment(it.str("merchant") ?: "", it.dbl("amount") ?: 0.0, it.long("date") ?: 0L, it.str("category")) }
  return findRecurring(payments, now).map { r ->
    val (color, icon) = look[r.merchant.lowercase()] ?: (null to null)
    r.copy(color = color, icon = icon)
  }
}

data class CategoryTrend(val id: String?, val name: String, val color: String, val icon: String?, val months: List<Double>)

/** Spending (or income) per category for the last `months` months (oldest first), biggest overall first. */
suspend fun categoryTrend(db: Db, months: Int = 6, now: Long = System.currentTimeMillis(), kind: String = "expense"): List<CategoryTrend> {
  val ranges = (0 until months).map { monthRange(it - months + 1, now) }
  val byId = LinkedHashMap<String, Pair<CategorySlice, DoubleArray>>()
  ranges.forEachIndexed { m, r ->
    for (c in categoryBreakdown(db, r.start, r.end, kind)) {
      byId.getOrPut(c.id ?: "none") { c to DoubleArray(months) }.second[m] = c.total
    }
  }
  return byId.values.map { (c, ms) -> CategoryTrend(c.id, c.name, c.color, c.icon, ms.toList()) }.sortedByDescending { it.months.sum() }
}

data class DaySpend(val total: Double, val count: Int)

/** Spending per day of a month (index 0 = the 1st): total and number of entries. */
suspend fun dailySpend(db: Db, start: Long, end: Long): List<DaySpend> {
  val days = Math.round((end - start) / 86_400_000.0).toInt()
  val out = MutableList(days) { DaySpend(0.0, 0) }
  val rows = db.all(
    """SELECT CAST((date - ?) / 86400000 AS INTEGER) AS d, SUM(amount) AS total, COUNT(*) AS count FROM transactions
     WHERE deleted = 0 AND type = 'expense' AND date >= ? AND date < ? GROUP BY d""",
    listOf(start, start, end),
  )
  for (r in rows) {
    val d = r.int("d") ?: continue
    if (d in out.indices) out[d] = DaySpend(r.dbl("total") ?: 0.0, r.int("count") ?: 0)
  }
  return out
}

/** A billing cycle with its spending; `count` and `top` (biggest categories, up to 3) only for the open one. */
data class CycleSpend(val start: Long, val end: Long, val statement: Long, val total: Double, val count: Int = 0, val top: List<CategorySlice> = emptyList())

data class CardStatement(
  val id: String,
  val name: String,
  val last4: String?,
  val network: String?,
  val limit: Double?,
  /** Null when the card has no statement day yet. */
  val open: CycleSpend?,
  val last: CycleSpend?,
)

/** Each credit card / pay-later account by billing cycle: the open one so far, and the last statement. */
suspend fun cardStatements(db: Db, now: Long = System.currentTimeMillis()): List<CardStatement> {
  val cards = listAccounts(db).filter { isCardLike(it.type) }
  /** Spent less what came back, and how many times. A bill paid is money in too, but no refund. */
  suspend fun spend(id: String, c: Cycle): Pair<Double, Int> {
    val (spent, back) = db.all("SELECT type, amount, merchant, note FROM transactions WHERE deleted = 0 AND type != 'transfer' AND account_id = ? AND date >= ? AND date < ?", listOf(id, c.start, c.end))
      .partition { it.str("type") == "expense" }
    val refunds = back.filter { r -> r.str("merchant") !in listOf("Card bill payment", "CRED discount") && listOfNotNull(r.str("merchant"), r.str("note")).none { isCardPayment(it) || isBillPayment(it) } }
    return maxOf(0.0, spent.sumOf { it.dbl("amount") ?: 0.0 } - refunds.sumOf { it.dbl("amount") ?: 0.0 }) to spent.size
  }
  return cards.map { a ->
    val day = a.billingDay
    if (day == null || day == 0) return@map CardStatement(a.id, a.name, a.last4, a.network, a.creditLimit, null, null)
    val (open, last) = cardCycles(day, now)
    val o = spend(a.id, open)
    val l = spend(a.id, last)
    val top = db.all(
      """SELECT t.category_id AS id, COALESCE(c.name, 'Uncategorised') AS name, COALESCE(c.color, '#8E8E93') AS color, c.icon AS icon, SUM(t.amount) AS total
           FROM transactions t LEFT JOIN categories c ON c.id = t.category_id
           WHERE t.deleted = 0 AND t.type = 'expense' AND t.account_id = ? AND t.date >= ? AND t.date < ?
           GROUP BY t.category_id ORDER BY total DESC LIMIT 3""",
      listOf(a.id, open.start, open.end),
    ).map(::sliceOf)
    CardStatement(
      a.id, a.name, a.last4, a.network, a.creditLimit,
      open = CycleSpend(open.start, open.end, open.statement, o.first, o.second, top),
      last = CycleSpend(last.start, last.end, last.statement, l.first),
    )
  }
}

data class BiggestExpense(val id: String, val amount: Double, val date: Long, val merchant: String?, val note: String?, val category: String?)

/** The single biggest expense in a period. */
suspend fun biggestExpense(db: Db, from: Long, to: Long): BiggestExpense? = db.first(
  """SELECT t.id, t.amount, t.date, t.merchant, t.note, c.name AS category FROM transactions t LEFT JOIN categories c ON c.id = t.category_id
     WHERE t.deleted = 0 AND t.type = 'expense' AND t.date >= ? AND t.date < ? ORDER BY t.amount DESC LIMIT 1""",
  listOf(from, to),
)?.let { BiggestExpense(it.str("id")!!, it.dbl("amount") ?: 0.0, it.long("date") ?: 0L, it.str("merchant"), it.str("note"), it.str("category")) }
