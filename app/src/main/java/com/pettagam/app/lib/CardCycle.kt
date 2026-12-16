package com.pettagam.app.lib

import java.util.Calendar
import kotlin.math.min

// Credit card billing cycles (unit-tested in CardCycleTest).

data class Cycle(val start: Long, val end: Long, val statement: Long)

/** The statement date in a month (m may overflow): the billing day, or the month's last day when it's shorter (31 → 28 Feb). */
private fun statementIn(y: Int, m: Int, day: Int): Calendar {
  val last = calendarOf(localTime(y, m + 1, 0)).get(Calendar.DAY_OF_MONTH)
  return calendarOf(localTime(y, m, min(day, last)))
}

private val Calendar.ymd get() = Triple(get(Calendar.YEAR), get(Calendar.MONTH), get(Calendar.DAY_OF_MONTH))

data class CardCycles(val open: Cycle, val last: Cycle)

/**
 * The open cycle (since the last statement, closing on the next one) and the last closed one.
 * A cycle runs from the day after one statement to the statement day itself, inclusive:
 * `start` and `end` are local midnights, end exclusive, so they plug straight into date queries.
 */
fun cardCycles(billingDay: Int, now: Long = System.currentTimeMillis()): CardCycles {
  val (y, m, today) = calendarOf(now).ymd
  // The next statement is this month's, unless it's already past.
  val k = if (today <= statementIn(y, m, billingDay).get(Calendar.DAY_OF_MONTH)) 0 else 1
  fun cycle(shift: Int): Cycle {
    val st = statementIn(y, m + shift, billingDay).ymd
    val prev = statementIn(y, m + shift - 1, billingDay).ymd
    return Cycle(
      start = localTime(prev.first, prev.second, prev.third + 1),
      end = localTime(st.first, st.second, st.third + 1),
      statement = localTime(st.first, st.second, st.third),
    )
  }
  return CardCycles(cycle(k), cycle(k - 1))
}

/** The next date (local midnight) that falls on `day` of a month, today included; 31 → the month's last day. */
fun nextMonthDay(day: Int, now: Long = System.currentTimeMillis()): Long {
  val (y, m, today) = calendarOf(now).ymd
  val here = statementIn(y, m, day)
  return (if (today <= here.get(Calendar.DAY_OF_MONTH)) here else statementIn(y, m + 1, day)).timeInMillis
}
