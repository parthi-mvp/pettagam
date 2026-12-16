package com.pettagam.app.lib

import kotlin.math.min

// Regular payments into an investment: SIP, RD installment, premium (tested in ScheduleTest).

/** Every `every` months (1, 3, 6 or 12), from the date `next` (a local midnight), for `amount`. */
data class Schedule(val amount: Double, val every: Int, val next: Long)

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

/** The next due date on or after today (the stored date rolls forward on its own). */
fun nextDue(s: Schedule, now: Long = System.currentTimeMillis()) = addMonths(s.next, firstIndex(s, now) * s.every)

/** Due dates from `from` (inclusive) up to `to` (inclusive), always stepped from the stored date. */
fun dueDates(s: Schedule, from: Long, to: Long): List<Long> {
  val out = mutableListOf<Long>()
  for (k in firstIndex(s, from) until 1200) {
    val t = addMonths(s.next, k * s.every)
    if (t > to) break
    out += t
  }
  return out
}
