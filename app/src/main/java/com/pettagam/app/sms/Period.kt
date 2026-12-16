package com.pettagam.app.sms

// Which messages an SMS scan reads. Pure (app/src/test).

import com.pettagam.app.lib.dayMonth
import java.util.Calendar

/** PeriodId: "new" | "7" | "30" | "90" | "month" | "lastMonth" | "custom" */
data class Range(val from: Long, val to: Long)

private const val DAY = 86_400_000L

private fun startOfDay(ms: Long) = Calendar.getInstance().apply {
  timeInMillis = ms
  set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

private fun monthStart(now: Long, offset: Int): Long {
  val d = Calendar.getInstance().apply { timeInMillis = now }
  return Calendar.getInstance().apply { clear(); set(d.get(Calendar.YEAR), d.get(Calendar.MONTH) + offset, 1) }.timeInMillis
}

/**
 * The time window for a period, or null when it can't be scanned yet (no previous import for
 * "new", or custom dates missing / reversed). `from` is exclusive, `to` inclusive. Custom dates
 * (`from` / `to`) are whole days: from the start of `from` to the end of `to`, never past now.
 */
fun periodRange(id: String, now: Long, cursor: Long, from: Long? = null, to: Long? = null): Range? = when (id) {
  "new" -> if (cursor in 1 until now) Range(cursor, now) else null
  "7", "30", "90" -> Range(startOfDay(now) - (id.toInt() - 1) * DAY - 1, now)
  "month" -> Range(monthStart(now, 0) - 1, now)
  "lastMonth" -> Range(monthStart(now, -1) - 1, monthStart(now, 0) - 1)
  "custom" -> if (from == null || to == null || from > to || from > now) null else Range(startOfDay(from) - 1, minOf(startOfDay(to) + DAY - 1, now))
  else -> null
}

/** "4:05 pm" (en-IN, hour numeric, minute 2-digit). */
internal fun timeLabel(ms: Long): String {
  val c = Calendar.getInstance().apply { timeInMillis = ms }
  val h = c.get(Calendar.HOUR).let { if (it == 0) 12 else it }
  return "$h:${c.get(Calendar.MINUTE).toString().padStart(2, '0')} ${if (c.get(Calendar.AM_PM) == Calendar.AM) "am" else "pm"}"
}

/** "4 Oct – 3 Nov", with years only when they aren't this year. */
fun rangeLabel(r: Range, now: Long): String {
  val year = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.YEAR)
  fun fmt(ms: Long) = dayMonth(ms, Calendar.getInstance().apply { timeInMillis = ms }.get(Calendar.YEAR) != year)
  val a = fmt(r.from + 1)
  val b = fmt(r.to)
  return if (a == b) a else "$a – $b"
}
