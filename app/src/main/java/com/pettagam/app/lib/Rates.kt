package com.pettagam.app.lib

import java.util.Calendar
import kotlin.math.min

// PPF, SSY and EPF: one rate for everyone, changed by the government, interest worked out monthly and credited each 31 March.

/** The rate from each date on. `cutoff`: money in by this day of the month earns for that month (0: from the next month). */
class RateBook(val cutoff: Int, private val from: List<Pair<Long, Double>>) {
  fun at(t: Long): Double = (from.lastOrNull { it.first <= t } ?: from.first()).second
  internal fun since(t: Long, rate: Double) = RateBook(cutoff, from.filter { it.first < t } + (t to rate))
}

private fun book(cutoff: Int, vararg r: Triple<Int, Int, Double>) = RateBook(cutoff, r.map { (y, m, rate) -> localTime(y, m - 1, 1) to rate })

// PPF and SSY: RBI Handbook table 108, all its editions since 2018, and the finance ministry's quarterly notices. Checked to Dec 2026.
private val PPF by lazy {
  book(5, Triple(2003, 3, 8.0), Triple(2011, 12, 8.6), Triple(2012, 4, 8.8), Triple(2013, 4, 8.7), Triple(2016, 4, 8.1), Triple(2016, 10, 8.0), Triple(2017, 4, 7.9), Triple(2017, 7, 7.8),
    Triple(2018, 1, 7.6), Triple(2018, 10, 8.0), Triple(2019, 7, 7.9), Triple(2020, 4, 7.1))
}
private val SSY by lazy {
  book(5, Triple(2014, 12, 9.1), Triple(2015, 4, 9.2), Triple(2016, 4, 8.6), Triple(2016, 10, 8.5), Triple(2017, 4, 8.4), Triple(2017, 7, 8.3), Triple(2018, 1, 8.1), Triple(2018, 10, 8.5),
    Triple(2019, 7, 8.4), Triple(2020, 4, 7.6), Triple(2023, 4, 8.0), Triple(2024, 1, 8.2))
}
// EPFO's yearly declarations.
private val EPF by lazy {
  book(0, Triple(2005, 4, 8.5), Triple(2010, 4, 9.5), Triple(2011, 4, 8.25), Triple(2012, 4, 8.5), Triple(2013, 4, 8.75), Triple(2015, 4, 8.8), Triple(2016, 4, 8.65), Triple(2017, 4, 8.55),
    Triple(2018, 4, 8.65), Triple(2019, 4, 8.5), Triple(2021, 4, 8.1), Triple(2022, 4, 8.15), Triple(2023, 4, 8.25))
}

private fun official(t: String) = when (t) { "ppf" -> PPF; "ssy" -> SSY; "epf" -> EPF; else -> null }

/** Today's official rate of a type that has one. The last known one carries on until the app learns a newer one. */
fun officialRate(t: String): Double? = official(t)?.at(Long.MAX_VALUE)

/**
 * The rates to use: the official ones, unless the person typed another. Theirs then counts from `since` (a change the app
 * doesn't know yet), or all along when no date is given (a company's own PF trust). Null for types without official rates.
 */
fun rateBook(t: String, own: Double?, since: Long?): RateBook? {
  val b = official(t) ?: return null
  if (own == null || own == 0.0 || own == officialRate(t)) return b
  return if (since != null && since != 0L) b.since(since, own) else RateBook(b.cutoff, listOf(0L to own))
}

/**
 * What money put in (+) and taken out (−) has grown to by `end`: each month earns on its lowest balance after the cutoff day,
 * and the year's interest joins the balance on 31 March. This year's interest so far is included.
 */
fun yearlyCredited(items: List<CashFlow>, rates: RateBook, end: Long): Double {
  val flows = items.filter { it.date <= end }.sortedBy { it.date }
  if (flows.isEmpty()) return 0.0
  val first = calendarOf(flows[0].date)
  var y = first.get(Calendar.YEAR)
  var m = first.get(Calendar.MONTH)
  var balance = 0.0
  var interest = 0.0
  var i = 0
  while (true) {
    val from = localTime(y, m, 1)
    if (from > end) break
    val to = localTime(y, m + 1, 1)
    val close = localTime(y, m, rates.cutoff + 1)
    while (i < flows.size && flows[i].date < close) balance += flows[i++].amount
    var low = balance
    while (i < flows.size && flows[i].date < to) { balance += flows[i++].amount; low = min(low, balance) }
    interest += maxOf(low, 0.0) * rates.at(from) / 1200 * ((min(end, to) - from).toDouble() / (to - from))
    if (m == Calendar.MARCH && end >= to) { balance += Math.round(interest); interest = 0.0 }
    if (++m > 11) { m = 0; y++ }
  }
  return balance + interest
}
