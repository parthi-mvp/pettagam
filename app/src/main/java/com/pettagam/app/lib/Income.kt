package com.pettagam.app.lib

import java.util.Calendar
import kotlin.math.abs
import kotlin.math.pow

// Money an investment pays its owner regularly while it runs: interest, rent, a pension, a policy's benefit. Kept as a Schedule (details.income).

/** What it's called and how often it can come, in months; the first is the usual one. */
data class IncomeOf(val label: String, val every: List<Int>)

fun incomeOf(t: String): IncomeOf? = when (t) {
  "fd", "corporate_fd" -> IncomeOf("Interest", listOf(3, 1, 12)) // only when it isn't kept in the deposit
  "po_td" -> IncomeOf("Interest", listOf(12))
  "po_mis" -> IncomeOf("Interest", listOf(1))
  "scss" -> IncomeOf("Interest", listOf(3))
  "bond" -> IncomeOf("Interest", listOf(12, 1, 3, 6))
  "sgb" -> IncomeOf("Interest", listOf(6))
  "reit", "invit" -> IncomeOf("Payout", listOf(3, 6))
  "real_estate" -> IncomeOf("Rent", listOf(1, 3, 6, 12))
  "lic" -> IncomeOf("Payout", listOf(12, 1, 3, 6))
  "nps", "apy" -> IncomeOf("Pension", listOf(1, 3, 6, 12))
  "other" -> IncomeOf("Income", listOf(1, 3, 6, 12))
  else -> null
}

private val PAID_EVERY = mapOf("monthly" to 1, "quarterly" to 3, "yearly" to 12)

/** How often a deposit's "interest paid" choice pays; null when it's kept until maturity. */
fun paidEvery(payout: String?) = PAID_EVERY[payout]

/** Does this one pay out along the way? A deposit that keeps its interest doesn't. */
fun paysIncome(t: String, payout: String?) = incomeOf(t) != null && (!hasPayoutMode(t) || paidEvery(payout) != null)

/** One payment, worked out from the rate. Null when the type has no fixed one (rent, a policy's benefit). */
fun usualIncome(t: String, principal: Double, rate: Double?, every: Int): Double? {
  val r = (if (t == "sgb") rate ?: 2.5 else rate)?.takeIf { it > 0 } ?: return null
  if (principal <= 0) return null
  val one = when (t) {
    // Banks and the post office compound by the quarter, whatever the payout: a month is a little less, a year a little more.
    "fd", "corporate_fd", "po_td" -> principal * ((1 + r / 400).pow(every / 3.0) - 1)
    "po_mis", "scss", "bond", "sgb" -> principal * r / 100 * every / 12
    else -> return null
  }
  return Math.round(one * 100) / 100.0
}

/** Bonds and the like pay on their face value, which may differ from what was paid for them. */
fun incomePrincipal(invested: Double, units: Double?, info: List<Pair<String, String>>): Double {
  val face = info.find { it.first.equals("Face value", true) }?.second?.replace(Regex("[^0-9.]"), "")?.toDoubleOrNull()
  return if (face != null && face > 0 && units != null && units > 0) face * units else invested
}

/**
 * The plan to keep: what was given, the rest worked out. Null when it pays nothing regular or the amount can't be known.
 * `now`: without a date of its own it starts with the next payment, so old ones aren't asked about.
 */
fun incomePlan(t: String, payout: String?, principal: Double, rate: Double?, start: Long?, maturity: Long?, now: Long, amount: Double? = null, every: Int? = null, next: Long? = null): Schedule? {
  if (!paysIncome(t, payout)) return null
  val e = paidEvery(payout).takeIf { hasPayoutMode(t) } ?: every ?: incomeOf(t)!!.every[0]
  val a = amount?.takeIf { it > 0 } ?: usualIncome(t, principal, rate, e) ?: return null
  val last = maturity?.takeIf { it != 0L }
  val first = next ?: nextDue(Schedule(a, e, if (t == "scss") quarterStart(start ?: now) else addMonths(start ?: now, e)), now)!!
  return if (last != null && first > last) null else Schedule(a, e, first, last)
}

/** SCSS pays on the first working day of April, July, October and January. */
private fun quarterStart(after: Long): Long {
  val c = calendarOf(after)
  return localTime(c.get(Calendar.YEAR), (c.get(Calendar.MONTH) / 3 + 1) * 3, 1)
}

/** Payments that should have come by now and have no entry near their day. Each entry answers for one. */
fun missedIncome(plan: Schedule, received: List<Long>, now: Long): List<Long> {
  val left = received.sorted().toMutableList()
  val near = minOf(20, plan.every * 13) * 86_400_000L
  return dueDates(plan, plan.next, now).filter { due ->
    val hit = left.filter { abs(it - due) <= near }.minByOrNull { abs(it - due) }
    if (hit != null) left.remove(hit)
    hit == null
  }
}
