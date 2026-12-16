package com.pettagam.app.reports

import kotlin.math.abs
import kotlin.math.max

// Recurring-payment detection (unit-tested in RecurringTest).

data class Payment(val merchant: String, val amount: Double, val date: Long, val category: String? = null)

data class Recurring(
  val merchant: String,
  /** "weekly" | "monthly" | "quarterly" | "yearly" */
  val cadence: String,
  /** Typical amount per payment (the median), and that spread over a month. */
  val amount: Double,
  val monthly: Double,
  val count: Int,
  val last: Long,
  /** When the next one is expected (last + typical gap). */
  val next: Long,
  val category: String?,
  /** The latest charge went up from the usual (a price rise): by how much, else null. */
  val rise: Double?,
  /** The latest charge. */
  val latest: Double,
  /** The category's colour and icon, filled in by recurringPayments() (Analytics.kt). */
  val color: String? = null,
  val icon: String? = null,
)

private const val DAY = 86_400_000.0
private val CADENCES = listOf("weekly" to 7.0, "monthly" to 30.44, "quarterly" to 91.3, "yearly" to 365.25)

private fun median(xs: List<Double>): Double {
  val s = xs.sorted()
  val m = s.size shr 1
  return if (s.size % 2 == 1) s[m] else (s[m - 1] + s[m]) / 2
}

/** Share of values within ±tol of the reference. */
private fun near(xs: List<Double>, ref: Double, tol: Double) = xs.count { abs(it - ref) <= ref * tol }.toDouble() / xs.size

/**
 * Payments to the same merchant at a steady gap (weekly / monthly / quarterly / yearly) and a steady
 * amount: subscriptions, rent, EMIs, bills. Irregular spending at the same place (Swiggy, a grocer)
 * fails the gap test. Ones that stopped (no payment for 1.5 gaps) are left out.
 */
fun findRecurring(payments: List<Payment>, now: Long = System.currentTimeMillis()): List<Recurring> {
  val groups = LinkedHashMap<String, MutableList<Payment>>()
  for (p in payments) {
    val key = p.merchant.trim().lowercase()
    if (key.isEmpty() || p.amount <= 0) continue
    groups.getOrPut(key) { mutableListOf() } += p
  }
  val out = mutableListOf<Recurring>()
  for (list in groups.values) {
    // Same-day duplicates (a retry, a split bill) count once.
    val byDate = list.sortedBy { it.date }
    val sorted = byDate.filterIndexed { i, p -> i == 0 || p.date - byDate[i - 1].date >= DAY }
    val gaps = (1 until sorted.size).map { (sorted[it].date - sorted[it - 1].date) / DAY }
    if (gaps.isEmpty()) continue
    val gap = median(gaps)
    val fit = CADENCES.find { abs(gap - it.second) <= it.second * 0.2 } ?: continue
    // Weekly and monthly need three payments; quarterly and yearly two (one gap) is all a year shows.
    if (sorted.size < (if (fit.second < 60) 3 else 2)) continue
    if (near(gaps, gap, 0.25) < 0.7) continue
    val amounts = sorted.map { it.amount }
    val amount = median(amounts)
    if (near(amounts, amount, 0.35) < 0.7) continue
    val last = sorted.last()
    if (now - last.date > gap * 1.5 * DAY) continue
    val usual = median(amounts.dropLast(1))
    val rise = if (last.amount - usual >= max(usual * 0.05, 10.0)) last.amount - usual else null
    out += Recurring(
      merchant = last.merchant.trim(),
      cadence = fit.first,
      amount = amount,
      monthly = amount * 30.44 / fit.second,
      count = sorted.size,
      last = last.date,
      next = last.date + Math.round(gap * DAY),
      category = last.category,
      rise = rise,
      latest = last.amount,
    )
  }
  return out.sortedByDescending { it.monthly }
}
