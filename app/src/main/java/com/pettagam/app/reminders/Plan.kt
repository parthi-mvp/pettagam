package com.pettagam.app.reminders

import com.pettagam.app.lib.calendarOf
import com.pettagam.app.lib.dayMonth
import com.pettagam.app.lib.enIN
import com.pettagam.app.lib.localTime
import java.util.Calendar

// Which reminders to schedule, and when.

/** Something with a date: a card bill, an EMI, a chit installment, an expected subscription charge. */
data class Due(
  val key: String,
  /** "HDFC Millennia bill", "Home loan EMI", "Netflix". */
  val label: String,
  /** "due" = must be paid; "expected" = a recurring charge that usually comes; "matures" = a deposit ends; "arrives" = money an investment pays you. */
  val verb: String,
  val amount: Double?,
  /** Local midnight of the day. */
  val date: Long,
  /** Screen to open when the reminder is tapped. */
  val url: String,
  /** Days before to remind, when it has its own (a vehicle's papers) rather than the one set for bills. */
  val leads: List<Int>? = null,
)

data class ReminderPrefs(val enabled: Boolean, val daysBefore: Int, val hour: Int, val bills: Boolean)
data class Planned(val id: String, val at: Long, val title: String, val body: String, val url: String)

private const val DAY = 86_400_000L
/** Look this far ahead; the plan is rebuilt every time the app opens or data changes. */
const val HORIZON_DAYS = 40
/** iOS keeps at most 64 pending; stay well under. */
const val MAX_REMINDERS = 48

private fun rupees(n: Double) = "₹${enIN(Math.round(n).toDouble())}"
private fun dayLabel(t: Long) = dayMonth(t, year = false)
private fun whenWord(days: Int) = if (days == 0) "today" else if (days == 1) "tomorrow" else "in $days days"

/**
 * For each due date: a heads-up `daysBefore` days ahead, and (for bills that must be paid) one on the
 * day itself, both at `hour`. Only ones still in the future and within the horizon, soonest first.
 */
fun planReminders(dues: List<Due>, prefs: ReminderPrefs, now: Long = System.currentTimeMillis()): List<Planned> {
  if (!prefs.enabled) return emptyList()
  val out = mutableListOf<Planned>()
  for (d in dues) {
    if ((d.verb == "expected" || d.verb == "arrives") && !prefs.bills) continue
    // A maturity gets a week's notice (time to decide: renew, or move the money) and one on the day.
    val leads = d.leads ?: if (d.verb == "matures") listOf(7, 0) else if (d.verb == "due") listOf(prefs.daysBefore, 0).distinct() else if (d.verb == "arrives") listOf(0) else listOf(prefs.daysBefore)
    for (lead in leads) {
      val day = calendarOf(d.date - lead * DAY)
      val at = localTime(day.get(Calendar.YEAR), day.get(Calendar.MONTH), day.get(Calendar.DAY_OF_MONTH), prefs.hour)
      if (at <= now || at > now + HORIZON_DAYS * DAY) continue
      val amount = if (d.amount != null && d.amount > 0) rupees(d.amount) else null
      out += Planned(
        id = "${d.key}:$lead",
        at = at,
        title = "${d.label} ${d.verb} ${whenWord(lead)}",
        body = listOfNotNull(
          if (d.verb == "matures" && amount != null) "≈ $amount" else amount,
          if (d.verb == "due") "pay by ${dayLabel(d.date)}" else if (d.verb == "matures" || d.leads != null) "on ${dayLabel(d.date)}" else "around ${dayLabel(d.date)}",
        ).joinToString(" · "),
        url = d.url,
      )
    }
  }
  return out.sortedBy { it.at }.take(MAX_REMINDERS)
}
