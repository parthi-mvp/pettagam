package com.pettagam.app.reminders

import com.pettagam.app.lib.incomeOf
import com.pettagam.app.db.Db
import com.pettagam.app.db.accountBalances
import com.pettagam.app.db.dbl
import com.pettagam.app.db.getSetting
import com.pettagam.app.db.isCardLike
import com.pettagam.app.db.listAccounts
import com.pettagam.app.db.listInvestments
import com.pettagam.app.db.listVehicles
import com.pettagam.app.db.setSetting
import com.pettagam.app.db.str
import com.pettagam.app.lib.calendarOf
import com.pettagam.app.lib.Paper
import com.pettagam.app.lib.SOON_DAYS
import com.pettagam.app.lib.daysTo
import com.pettagam.app.lib.localTime
import com.pettagam.app.lib.papersOf
import com.pettagam.app.lib.money
import com.pettagam.app.lib.nextDue
import com.pettagam.app.lib.nextMonthDay
import com.pettagam.app.lib.parseDetails
import com.pettagam.app.lib.scheduleOf
import com.pettagam.app.lib.yearlyMinimum
import com.pettagam.app.reports.Recurring
import com.pettagam.app.reports.chitStatuses
import com.pettagam.app.reports.recurringPayments
import org.json.JSONArray
import java.util.Calendar

private const val HIDDEN_KEY = "recurring_hidden"
private fun midnight(t: Long) = calendarOf(t).let { localTime(it.get(Calendar.YEAR), it.get(Calendar.MONTH), it.get(Calendar.DAY_OF_MONTH)) }

/** Merchants the user marked "not a subscription" (this phone only). Lower-cased. */
suspend fun hiddenRecurring(db: Db): List<String> = try {
  val a = JSONArray(getSetting(db, HIDDEN_KEY) ?: "[]")
  (0 until a.length()).map { a.getString(it) }
} catch (_: Exception) {
  emptyList()
}

suspend fun setRecurringHidden(db: Db, merchant: String, hidden: Boolean) {
  val key = merchant.trim().lowercase()
  val list = hiddenRecurring(db).filter { it != key }
  setSetting(db, HIDDEN_KEY, JSONArray(if (hidden) list + key else list).toString())
}

suspend fun clearRecurringHidden(db: Db) = setSetting(db, HIDDEN_KEY, "[]")

/** Recurring payments, without the ones marked "not a subscription". */
suspend fun visibleRecurring(db: Db, now: Long = System.currentTimeMillis()): List<Recurring> {
  val all = recurringPayments(db, now)
  val hidden = hiddenRecurring(db)
  return all.filter { it.merchant.lowercase() !in hidden }
}

/** Everything with a date coming up: card bills, EMIs, chit installments, a vehicle's papers and expected recurring charges. */
suspend fun collectDues(db: Db, now: Long = System.currentTimeMillis()): List<Due> {
  val accounts = listAccounts(db)
  val balances = accountBalances(db)
  val investments = listInvestments(db)
  val recurring = visibleRecurring(db, now)
  val dues = mutableListOf<Due>()
  for (a in accounts) {
    val owed = balances[a.id] ?: 0.0
    val dueDay = a.dueDay
    if (dueDay == null || dueDay == 0 || owed < 1) continue
    val url = "/account-form?id=${a.id}"
    if (isCardLike(a.type)) dues += Due("card-${a.id}", "${a.name} bill", "due", owed, nextMonthDay(dueDay, now), url)
    else if (a.type == "loan") dues += Due("emi-${a.id}", "${a.name} EMI", "due", a.emi, nextMonthDay(dueDay, now), url)
  }
  for (c in chitStatuses(db, investments)) {
    val next = c.summary.next
    val nextDueDate = c.summary.nextDueDate
    if (c.summary.done || next == null || nextDueDate == null || nextDueDate == 0L) continue
    dues += Due("chit-${c.id}", "${c.name} installment", "due", next.net, midnight(nextDueDate), "/investment/${c.id}")
  }
  // Investments: regular payments (SIP, RD, premium), maturities, and PPF / SSY's yearly minimum.
  val n = calendarOf(now)
  val fyStart = localTime(if (n.get(Calendar.MONTH) >= 3) n.get(Calendar.YEAR) else n.get(Calendar.YEAR) - 1, 3, 1)
  val paidThisYear = db.all(
    """SELECT investment_id AS id, SUM(amount) AS paid FROM investment_entries
       WHERE deleted = 0 AND kind IN ('buy', 'contribution') AND date >= ? GROUP BY investment_id""",
    listOf(fyStart),
  ).associate { it.str("id") to (it.dbl("paid") ?: 0.0) }
  for (inv in investments) {
    if (inv.type == "chit") continue
    val url = "/investment/${inv.id}"
    val schedule = parseDetails(inv).schedule
    val kind = scheduleOf(inv.type)
    val maturity = inv.maturityDate?.takeIf { it != 0L }
    if (schedule != null && kind != null && (maturity == null || maturity >= now)) {
      nextDue(schedule, now)?.let { dues += Due("plan-${inv.id}", "${inv.name} ${kind.label.lowercase()}", "due", schedule.amount, it, url) }
    }
    parseDetails(inv).income?.let { plan -> nextDue(plan, now)?.let { dues += Due("inc-${inv.id}", "${inv.name} ${incomeOf(inv.type)?.label?.lowercase() ?: "income"}", "arrives", plan.amount, it, url) } }
    if (maturity != null && maturity >= midnight(now)) {
      dues += Due("mat-${inv.id}", inv.name, "matures", (parseDetails(inv).maturityAmount ?: inv.currentValue).takeIf { it != 0.0 }, midnight(maturity), url)
    }
    val min = yearlyMinimum(inv.type)
    if (min != null && (paidThisYear[inv.id] ?: 0.0) < min) {
      val fyEnd = localTime(calendarOf(fyStart).get(Calendar.YEAR) + 1, 2, 31)
      dues += Due("min-${inv.id}", "${inv.name}: ${money(min)} yearly minimum", "due", null, fyEnd, url)
    }
  }

  for (d in papersOf(listVehicles(db))) {
    if (daysTo(d.date, now) < 0) continue
    // "Swift insurance expires in 7 days", "Swift service is due today".
    dues += Due(
      "paper-${d.vehicle.id}-${d.paper.name}", "${d.vehicle.name} ${d.paper.label.let { if (it == "PUC" || it == "RC") it else it.lowercase() }}",
      if (d.paper == Paper.Service) "is due" else "expires", null, d.date, "/vehicle?id=${d.vehicle.id}", leads = listOf(SOON_DAYS, 7, 0),
    )
  }

  for (r in recurring) {
    if (r.next < now - 86_400_000L) continue
    dues += Due("rec-${r.merchant.lowercase()}", r.merchant, "expected", r.amount, midnight(r.next), "/reports?tab=bills")
  }
  return dues
}
