package com.pettagam.app.lib

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

// Chit fund maths (auction chits under the Chit Funds Act, 1982). Pure, unit-tested in ChitTest.
//
// Each month one member takes the pot by bidding the biggest discount D.
//   prize to the winner     = chit value − D
//   foreman commission      = commission% × chit value (paid out of D; capped at 7% since 2019)
//   dividend to each member = (D − commission) ÷ members   ("share of discount", winner included)
//   GST on commission       = 18% (since Jul 2022), spread across members' monthly bills
//   net installment         = subscription − dividend + GST share
// Dividends are applied to the same month's installment, as most Tamil Nadu chits do.
//
// The chit's details (ChitDetails) live in lib/Invest.kt. Renamed from the TS to share the lib package:
// chit.ts `xirr` → chitXirr, `addMonths` → chitAddMonths (it rolls over, unlike lib/Schedule.kt's), `Flow` → CashFlow.

data class ChitAuction(val m: Int, val discount: Double)

object CHIT_DEFAULTS {
  const val commissionPct = 5.0
  const val gstPct = 18.0
}

const val MAX_COMMISSION_PCT = 7.0
// Often cited cap on discount; not enforced, only warned about. Check the chit agreement.
const val DISCOUNT_WARN_PCT = 40.0

data class ChitPlan(
  val value: Double,
  val months: Int,
  val members: Int,
  val sub: Double,
  val commission: Double,
  val gstPerMember: Double,
  val auctions: Map<Int, Double>,
  val wonMonth: Int?,
)

fun chitPlan(d: ChitDetails): ChitPlan? {
  val value = d.chitValue ?: 0.0
  val months = d.months ?: 0
  if (!(value > 0) || months < 2) return null
  val m = d.members
  val members = if (m != null && m > 0) m else months
  val commission = value * (d.commissionPct ?: CHIT_DEFAULTS.commissionPct) / 100
  val inst = d.installment
  val won = d.wonMonth
  return ChitPlan(
    value = value,
    months = months,
    members = members,
    sub = if (inst != null && inst > 0) inst else value / members,
    commission = commission,
    gstPerMember = commission * (d.gstPct ?: CHIT_DEFAULTS.gstPct) / 100 / members,
    auctions = (d.auctions ?: emptyList()).filter { it.m in 1..months && it.discount >= 0 }.associate { it.m to it.discount },
    wonMonth = if (won != null && won >= 1 && won <= months) won else null,
  )
}

data class MonthMath(val dividend: Double, val net: Double, val prize: Double)

/** One month's money given that month's auction discount. */
fun monthMath(p: ChitPlan, discount: Double): MonthMath {
  val dividend = max(0.0, discount - p.commission) / p.members
  return MonthMath(dividend, p.sub - dividend + p.gstPerMember, p.value - discount)
}

/**
 * Discount assumed for a month with no recorded auction: the average of the last three recorded
 * before it (discounts usually shrink as a chit ages), or just the commission (no dividend) if none.
 * The final month has no one left to bid against, so only the commission is deducted.
 */
fun assumedDiscount(p: ChitPlan, m: Int): Double {
  if (m >= p.months) return p.commission
  val recent = p.auctions.entries.filter { it.key < m }.sortedBy { it.key }.takeLast(3).map { it.value }
  return if (recent.isNotEmpty()) recent.sum() / recent.size else p.commission
}

data class ChitMonth(val m: Int, val discount: Double, val dividend: Double, val net: Double, val prize: Double, val recorded: Boolean)

fun chitSchedule(p: ChitPlan): List<ChitMonth> = (1..p.months).map { m ->
  val recorded = p.auctions.containsKey(m)
  val discount = if (recorded) p.auctions.getValue(m) else assumedDiscount(p, m)
  val mm = monthMath(p, discount)
  ChitMonth(m, discount, mm.dividend, mm.net, mm.prize, recorded)
}

/** `new Date(y, m + k, d)`: a day past the month's end rolls into the next (31 Jan + 1 → 3 Mar). */
fun chitAddMonths(ms: Long, k: Int): Long {
  val d = calendarOf(ms)
  return localTime(d.get(java.util.Calendar.YEAR), d.get(java.util.Calendar.MONTH) + k, d.get(java.util.Calendar.DAY_OF_MONTH))
}

/** Monthly rate where the flows' present value is zero (flows must change sign); null if none in range. */
fun irr(flows: List<Double>): Double? {
  val npv = { r: Double -> flows.foldIndexed(0.0) { t, s, f -> s + f / (1 + r).pow(t) } }
  return bisect(npv, -0.99, 1.0)
}

data class ChitXirr(val pct: Double, val kind: String)

/**
 * Annual rate for dated cash flows (like Excel XIRR), labelled by what it means:
 * "return" when you put money in first and get it back later, "cost" when you got money first (like a loan).
 */
fun chitXirr(flows: List<CashFlow>): ChitXirr? {
  if (flows.size < 2) return null
  val t0 = flows.minOf { it.date }
  val npv = { r: Double -> flows.sumOf { it.amount / (1 + r).pow((it.date - t0) / (365 * 86_400_000.0)) } }
  val r = bisect(npv, -0.99, 10.0) ?: return null
  // Present value falls as the rate rises for investments, rises for loans.
  val kind = if (npv(r + 1e-4) < npv(r - 1e-4)) "return" else "cost"
  return ChitXirr(r * 100, kind)
}

private fun bisect(f: (Double) -> Double, lo0: Double, hi0: Double): Double? {
  var lo = lo0
  var hi = hi0
  var flo = f(lo)
  if (!flo.isFinite() || flo * f(hi) > 0) return null
  repeat(200) {
    val mid = (lo + hi) / 2
    val fm = f(mid)
    if (flo * fm <= 0) hi = mid
    else {
      lo = mid
      flo = fm
    }
  }
  return (lo + hi) / 2
}

private fun annualPct(monthly: Double) = ((1 + monthly).pow(12) - 1) * 100

data class CashEntry(val kind: String, val amount: Double, val date: Long, val units: Double?)

data class ChitSummary(
  val schedule: List<ChitMonth>,
  val paid: Double,
  val paidCount: Int,
  val received: Double,
  val prized: Boolean,
  val pendingPrize: Double,
  val remainingDues: Double,
  val finalPayout: Double,
  val result: Double,
  val dividendsSoFar: Double,
  val rate: ChitXirr?,
  val next: ChitMonth?,
  val nextDueDate: Long?,
  val endDate: Long,
  val done: Boolean,
)

/** Where this chit stands: paid, dividends, prize, what's left, the projected result and its yearly rate. */
fun chitSummary(p: ChitPlan, entries: List<CashEntry>, startDate: Long?, now: Long = System.currentTimeMillis()): ChitSummary {
  val contrib = entries.filter { it.kind == "contribution" || it.kind == "buy" }
  val payouts = entries.filter { it.kind == "payout" }
  val paid = contrib.sumOf { it.amount }
  // `units` on a chit contribution = how many installments it covers (an opening balance can cover several).
  val paidCount = min(p.months, contrib.sumOf { e -> e.units?.takeIf { it > 0 }?.let { Math.round(it).toInt() } ?: 1 })
  val received = payouts.sumOf { it.amount }
  val schedule = chitSchedule(p)
  val prized = received > 0 || p.wonMonth != null
  val pendingPrize = if (p.wonMonth != null && received == 0.0) schedule[p.wonMonth - 1].prize else 0.0
  val remaining = schedule.drop(paidCount)
  val remainingDues = remaining.sumOf { it.net }
  val finalPayout = if (prized) 0.0 else schedule[p.months - 1].prize
  val result = received + pendingPrize + finalPayout - paid - remainingDues

  val first = startDate ?: if (contrib.isNotEmpty()) contrib.minOf { it.date } else now
  fun due(m: Int) = max(now, chitAddMonths(first, m - 1))
  val flows = contrib.map { CashFlow(-it.amount, it.date) } + payouts.map { CashFlow(it.amount, it.date) } + remaining.map { CashFlow(-it.net, due(it.m)) } +
    (if (pendingPrize != 0.0) listOf(CashFlow(pendingPrize, due(p.wonMonth!!))) else emptyList()) +
    (if (finalPayout != 0.0) listOf(CashFlow(finalPayout, due(p.months))) else emptyList())

  return ChitSummary(
    schedule = schedule,
    paid = paid,
    paidCount = paidCount,
    received = received,
    prized = prized,
    pendingPrize = pendingPrize,
    remainingDues = remainingDues,
    finalPayout = finalPayout,
    result = result,
    dividendsSoFar = schedule.take(paidCount).sumOf { it.dividend },
    rate = chitXirr(flows),
    next = remaining.firstOrNull(),
    nextDueDate = remaining.firstOrNull()?.let { chitAddMonths(first, it.m - 1) },
    endDate = chitAddMonths(first, p.months - 1),
    done = paidCount >= p.months,
  )
}

/** Yearly cost of winning month `m`'s auction with `discount`: prize now, then the remaining net installments. */
fun bidCostPct(p: ChitPlan, m: Int, discount: Double): Double? {
  if (m < 1 || m >= p.months) return null
  val schedule = chitSchedule(p)
  val now = monthMath(p, discount)
  val flows = listOf(now.prize - now.net) + schedule.drop(m).map { -it.net }
  return irr(flows)?.let(::annualPct)
}

/** Biggest discount you can bid in month `m` and still keep the yearly cost at or under `targetPct`. */
fun maxDiscountFor(p: ChitPlan, m: Int, targetPct: Double): Double? {
  val lo = p.commission
  val hi = p.value * 0.5
  val at = { d: Double -> bidCostPct(p, m, d) }
  val cLo = at(lo)
  if (cLo == null || cLo > targetPct) return null
  if ((at(hi) ?: Double.POSITIVE_INFINITY) <= targetPct) return hi
  val d = bisect({ x -> (at(x) ?: Double.POSITIVE_INFINITY) - targetPct }, lo, hi)
  return d?.let { floor(it) }
}

/** Yearly return from paying every installment from month `m` and taking the last month's payout. */
fun waitReturnPct(p: ChitPlan, m: Int): Double? {
  if (m < 1 || m > p.months) return null
  val rest = chitSchedule(p).drop(m - 1)
  val flows = rest.mapIndexed { i, x -> -x.net + if (i == rest.size - 1) x.prize else 0.0 }
  return irr(flows)?.let(::annualPct)
}
