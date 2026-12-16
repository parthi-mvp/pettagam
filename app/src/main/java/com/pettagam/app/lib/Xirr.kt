package com.pettagam.app.lib

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sign

// Annualised return from dated cash flows (unit-tested in XirrTest).
//
// Money you put in is negative, money you got back (and what it's worth today) positive. XIRR is the
// yearly rate at which all of them, discounted to the first date, add up to zero: the honest "% a
// year" for SIPs and top-ups, where a plain gain % over the total misleads.

data class CashFlow(val amount: Double, val date: Long)

private const val YEAR = 365 * 86_400_000.0

private fun npv(rate: Double, flows: List<CashFlow>, t0: Long) = flows.sumOf { it.amount / (1 + rate).pow((it.date - t0) / YEAR) }

/** As a fraction (0.12 = 12% a year); null when it can't be worked out (no money both in and out, or too short). */
fun xirr(flows: List<CashFlow>, minDays: Int = 0): Double? {
  val fs = flows.filter { it.amount != 0.0 && it.amount.isFinite() }.sortedBy { it.date }
  if (fs.size < 2 || fs.none { it.amount < 0 } || fs.none { it.amount > 0 }) return null
  val t0 = fs[0].date
  if ((fs.last().date - t0) / 86_400_000.0 < minDays) return null
  // Bisection on a bracket that always holds the answer for sane portfolios (−99.99% … +100,000%).
  var lo = -0.9999
  var hi = 1000.0
  var fLo = npv(lo, fs, t0)
  val fHi = npv(hi, fs, t0)
  if (sign(fLo) == sign(fHi)) return null
  repeat(200) {
    val mid = (lo + hi) / 2
    val fMid = npv(mid, fs, t0)
    if (abs(fMid) < 1e-7 || hi - lo < 1e-10) return mid
    if (sign(fMid) == sign(fLo)) {
      lo = mid
      fLo = fMid
    } else hi = mid
  }
  return (lo + hi) / 2
}
