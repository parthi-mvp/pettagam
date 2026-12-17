package com.pettagam.app.lib

import kotlin.math.min

// Regular payments into an investment: SIP, RD installment, premium (tested in ScheduleTest).

/** Every `every` months (1, 3, 6 or 12), from the date `next` (a local midnight), for `amount`; `last` is the final one (a premium paid for 8 of 16 years), null = no end. */
data class Schedule(val amount: Double, val every: Int, val next: Long, val last: Long? = null)

/** `t` moved by `months`, keeping the day (31 Jan + 1 → 28/29 Feb). */
fun addMonths(t: Long, months: Int): Long {
  val d = calendarOf(t)
  val day = d.get(java.util.Calendar.DAY_OF_MONTH)
  val first = calendarOf(localTime(d.get(java.util.Calendar.YEAR), d.get(java.util.Calendar.MONTH) + months, 1))
  val last = first.getActualMaximum(java.util.Calendar.DAY_OF_MONTH)
  return localTime(first.get(java.util.Calendar.YEAR), first.get(java.util.Calendar.MONTH), min(day, last))
}

private fun midnight(t: Long): Long {
  val d = calendarOf(t)
  return localTime(d.get(java.util.Calendar.YEAR), d.get(java.util.Calendar.MONTH), d.get(java.util.Calendar.DAY_OF_MONTH))
}

/** Which installment (0 = the stored date) is the first on or after `now`'s day. */
private fun firstIndex(s: Schedule, now: Long): Int {
  val today = midnight(now)
  var k = 0
  while (addMonths(s.next, k * s.every) < today && k < 1200) k++
  return k
}

/** The next due date on or after today (the stored date rolls forward on its own). Null once the last one is past. */
fun nextDue(s: Schedule, now: Long = System.currentTimeMillis()): Long? = addMonths(s.next, firstIndex(s, now) * s.every).takeIf { s.last == null || it <= s.last }

/** Due dates from `from` (inclusive) up to `to` (inclusive), always stepped from the stored date. */
fun dueDates(s: Schedule, from: Long, to: Long): List<Long> {
  val out = mutableListOf<Long>()
  for (k in firstIndex(s, from) until 1200) {
    val t = addMonths(s.next, k * s.every)
    if (t > to || (s.last != null && t > s.last)) break
    out += t
  }
  return out
}

/** How many payments there are from the first (`start`) to the last, both counted. Null when it doesn't end. */
fun totalPayments(s: Schedule, start: Long): Int? {
  val a = calendarOf(start)
  val b = calendarOf(s.last ?: return null)
  fun months(c: java.util.Calendar) = c.get(java.util.Calendar.YEAR) * 12 + c.get(java.util.Calendar.MONTH)
  return ((months(b) - months(a)) / s.every + 1).takeIf { it > 0 }
}
