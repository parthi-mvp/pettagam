package com.pettagam.app.lib

import kotlin.math.max

// Loan payoff maths (unit-tested in LoanTest).

data class Payoff(val months: Int, val interest: Double, val endsOn: Long)

/**
 * Month by month from today's outstanding: interest at rate/12, then the EMI. Null when the EMI
 * doesn't even cover the interest (the loan never ends), or after 50 years.
 */
fun payoff(balance: Double, ratePa: Double, emi: Double, now: Long = System.currentTimeMillis()): Payoff? {
  if (!(balance > 0)) return Payoff(0, 0.0, now)
  val r = max(ratePa, 0.0) / 1200
  if (!(emi > balance * r)) return null
  var left = balance
  var interest = 0.0
  var months = 0
  while (left > 0.005 && months < 600) {
    val i = left * r
    interest += i
    left = left + i - emi
    months++
  }
  if (left > 0.005) return null
  val c = calendarOf(now)
  return Payoff(months, Math.round(interest).toDouble(), localTime(c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH) + months, 1))
}

data class PrepaySavings(val months: Int, val interest: Double)

/** What paying `lump` off today saves, keeping the same EMI (the loan ends sooner). */
fun prepaySavings(balance: Double, ratePa: Double, emi: Double, lump: Double): PrepaySavings? {
  val before = payoff(balance, ratePa, emi) ?: return null
  val after = payoff(max(balance - lump, 0.0), ratePa, emi) ?: return null
  return PrepaySavings(before.months - after.months, before.interest - after.interest)
}
