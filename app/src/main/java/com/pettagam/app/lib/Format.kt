package com.pettagam.app.lib

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Calendar

// en-IN formatting by hand: Android's ICU data differs by version ("Sep" vs "Sept", grouping), and the
// Expo app's output is the reference.

/** en-IN short month names, as the Expo app shows them (September is "Sept"). */
val MONTHS_SHORT = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sept", "Oct", "Nov", "Dec")
private val WEEKDAYS_SHORT = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")

/** JS `new Date(y, m, d, h, min).getTime()`: local time, m 0-based, overflow rolls over (day 0 = the month before's last day). */
fun localTime(y: Int, m: Int, d: Int, h: Int = 0, min: Int = 0): Long =
  Calendar.getInstance().apply { clear(); set(y, m, d, h, min, 0) }.timeInMillis

/** A Calendar at `ms` in the phone's time zone. */
fun calendarOf(ms: Long): Calendar = Calendar.getInstance().apply { timeInMillis = ms }

private val Calendar.y get() = get(Calendar.YEAR)
private val Calendar.mo get() = get(Calendar.MONTH)
private val Calendar.d get() = get(Calendar.DAY_OF_MONTH)

/** `n.toLocaleString('en-IN', { minimumFractionDigits, maximumFractionDigits })`: lakh grouping (1,23,456.5). */
fun enIN(n: Double, minFrac: Int = 0, maxFrac: Int = 3): String {
  if (n.isNaN()) return "NaN"
  if (n.isInfinite()) return if (n < 0) "-∞" else "∞"
  var s = BigDecimal(n.toString()).abs().setScale(maxFrac, RoundingMode.HALF_UP).toPlainString()
  if (maxFrac > minFrac && s.contains('.')) {
    while (s.length - s.indexOf('.') - 1 > minFrac && s.endsWith('0')) s = s.dropLast(1)
    if (s.endsWith('.')) s = s.dropLast(1)
  }
  val int = s.substringBefore('.')
  val frac = s.substringAfter('.', "")
  val grouped = if (int.length <= 3) int else int.dropLast(3).reversed().chunked(2).joinToString(",").reversed() + "," + int.takeLast(3)
  return (if (n < 0) "-" else "") + grouped + (if (frac.isNotEmpty()) ".$frac" else "")
}

/** JS `n.toFixed(digits)`. */
fun toFixed(n: Double, digits: Int): String {
  val s = BigDecimal(n).setScale(digits, RoundingMode.HALF_UP).toPlainString()
  return if (n < 0 && !s.startsWith("-")) "-$s" else s
}

fun money(n: Double, decimals: Boolean = false): String {
  val v = if (n.isNaN()) 0.0 else n
  val body = enIN(kotlin.math.abs(v), if (decimals) 2 else 0, if (decimals) 2 else 0)
  return (if (v < 0) "-" else "") + "₹" + body
}

fun pct(n: Double) = "${if (n >= 0) "+" else ""}${toFixed(n, 1)}%"

/** "04 Oct 2026" */
fun dateLabel(ms: Long): String {
  val c = calendarOf(ms)
  return "${c.d.toString().padStart(2, '0')} ${MONTHS_SHORT[c.mo]} ${c.y}"
}

/** "Oct 26" */
fun monthLabel(ms: Long): String {
  val c = calendarOf(ms)
  return "${MONTHS_SHORT[c.mo]} ${(c.y % 100).toString().padStart(2, '0')}"
}

data class MonthRange(val start: Long, val end: Long)

fun monthRange(offset: Int = 0, base: Long = System.currentTimeMillis()): MonthRange {
  val c = calendarOf(base)
  return MonthRange(localTime(c.y, c.mo + offset, 1), localTime(c.y, c.mo + offset + 1, 1))
}

private val YMD = Regex("""^(\d{4})-(\d{1,2})-(\d{1,2})$""")
private val DMY = Regex("""^(\d{1,2})[/-](\d{1,2})[/-](\d{2,4})$""")

/** Parse "dd/mm/yyyy", "dd-mm-yyyy" or "yyyy-mm-dd" to epoch ms; null if invalid. */
fun parseDate(s: String): Long? {
  val t = s.trim()
  // Date() rolls 31/02 over to 3 March; reject days and months that don't exist instead.
  fun ymd(y: Int, mo: Int, d: Int): Long? {
    if (y < 100) return null // JS reads years 0–99 as 1900–1999, which never round-trips
    val ms = localTime(y, mo - 1, d)
    val c = calendarOf(ms)
    return if (c.y == y && c.mo == mo - 1 && c.d == d) ms else null
  }
  YMD.find(t)?.let { m -> return ymd(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()) }
  DMY.find(t)?.let { m ->
    val y = m.groupValues[3]
    return ymd(if (y.length == 2) 2000 + y.toInt() else y.toInt(), m.groupValues[2].toInt(), m.groupValues[1].toInt())
  }
  return null
}

fun toInputDate(ms: Long?): String {
  if (ms == null || ms == 0L) return ""
  val c = calendarOf(ms)
  return "${c.d.toString().padStart(2, '0')}/${(c.mo + 1).toString().padStart(2, '0')}/${c.y}"
}

/** Money with paise only when there are any: ₹8,500 but ₹193.64. */
fun moneyExact(n: Double) = money(n, Math.round(n * 100) % 100 != 0L)

private val LOWER = Regex("[a-z]")
private val CAPS4 = Regex("[A-Z]{4}")
private val CAPS_WORD = Regex("[A-Z]{4,}")

/**
 * Tames SMS merchant names for display: "CRAZY SANDWICH" → "Crazy Sandwich",
 * "PTM*ZOMATO LIMITED" → "PTM*Zomato Limited". Only all-caps names change, and words of
 * 3 letters or fewer stay as they are (SBI, UPI, K T). Mixed-case names are left alone.
 */
fun tidyName(s: String): String {
  if (LOWER.containsMatchIn(s) || !CAPS4.containsMatchIn(s)) return s
  return CAPS_WORD.replace(s) { it.value[0] + it.value.substring(1).lowercase() }
}

private fun midnight(t: Long): Long {
  val c = calendarOf(t)
  return localTime(c.y, c.mo, c.d)
}

/** Day heading for lists: "Today", "Yesterday", "Mon, 3 Nov" (year added when it isn't this year). */
fun dayLabel(ms: Long, now: Long = System.currentTimeMillis()): String {
  val diff = Math.round((midnight(now) - midnight(ms)) / 86_400_000.0)
  if (diff == 0L) return "Today"
  if (diff == 1L) return "Yesterday"
  val c = calendarOf(ms)
  val sameYear = c.y == calendarOf(now).y
  return "${WEEKDAYS_SHORT[c.get(Calendar.DAY_OF_WEEK) - 1]}, ${c.d} ${MONTHS_SHORT[c.mo]}" + (if (sameYear) "" else ", ${c.y}") // en-IN: "Wed, 3 Sept, 2025"
}

/** "4 Oct 2026" (year) or "4 Oct". */
fun dayMonth(ms: Long, year: Boolean = true): String {
  val c = calendarOf(ms)
  return "${c.d} ${MONTHS_SHORT[c.mo]}" + (if (year) " ${c.y}" else "")
}

/** "4 Oct 2026", or "4 Oct – 9 Nov 2026" for a span (the earlier year shown only when it differs). */
fun dateSpan(from: Long, to: Long): String {
  if (midnight(from) == midnight(to)) return dayMonth(to, true)
  return "${dayMonth(from, calendarOf(from).y != calendarOf(to).y)} – ${dayMonth(to, true)}"
}
