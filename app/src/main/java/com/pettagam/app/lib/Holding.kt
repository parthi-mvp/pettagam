package com.pettagam.app.lib

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

// What an investment holds and is worth, from its entries (unit-tested in HoldingTest).
//
// Everything is derived from the entry list, never nudged in place, so deleting or editing an entry,
// or two phones adding entries at once, always gives the right answer.

/** kind: "buy" | "sell" | "contribution" | "dividend" | "interest" | "payout" | "valuation" */
data class Flow(val kind: String, val date: Long, val amount: Double, val units: Double? = null)

/** How interest grows on a deposit: "quarterly" (FD, RD), "yearly" (PPF, NSC), or "none" (paid out). */
typealias Compounding = String

data class Holding(
  /** Units / grams held now; null when the investment isn't counted in units. */
  val units: Double?,
  /** Cost of what's still held (average cost: a sale takes out its share of the cost). */
  val invested: Double,
  /** Profit (or loss) already taken by selling or redeeming. */
  val realised: Double,
  /** Dividends and interest received. */
  val income: Double,
  val value: Double,
  /** Per unit: the live price, else the last price seen in an entry. */
  val price: Double?,
  /** Where the value comes from, to say so on screen: "price" | "rate" | "valuation" | "cost". */
  val basis: String,
  /** Date of the valuation or price the value rests on. */
  val asOf: Long?,
)

/** A market price and when it was fetched. */
data class LivePrice(val price: Double, val at: Long)

private const val YEAR = 365.25 * 86_400_000
private val IN = setOf("buy", "contribution")
private val OUT = setOf("sell", "payout")

fun growth(ratePa: Double, compounding: Compounding, from: Long, to: Long): Double {
  val years = max(0.0, (to - from) / YEAR)
  if (compounding == "quarterly") return (1 + ratePa / 400).pow(4 * years)
  if (compounding == "yearly") return (1 + ratePa / 100).pow(years)
  return 1.0
}

fun holding(
  flows: List<Flow>,
  units: Boolean,
  rate: Double? = null,
  compounding: Compounding? = null,
  maturity: Long? = null,
  live: LivePrice? = null,
  now: Long = System.currentTimeMillis(),
): Holding {
  fun order(k: String) = if (k in IN) 0 else if (k in OUT) 1 else 2
  val sorted = flows.sortedWith(compareBy({ it.date }, { order(it.kind) }))
  var held = 0.0
  var hasUnits = false
  var cost = 0.0
  var realised = 0.0
  var income = 0.0
  var price: Double? = null
  var priceAt: Long? = null
  // The last valuation, and money in (+) / out (−) after it, dated, for growth.
  var base: CashFlow? = null
  var after = mutableListOf<CashFlow>()

  for (f in sorted) {
    val u = if (f.units != null && f.units > 0) f.units else null
    if (f.kind in IN) {
      cost += f.amount
      if (u != null) {
        held += u
        hasUnits = true
        price = f.amount / u
        priceAt = f.date
      }
      after += CashFlow(f.amount, f.date)
    } else if (f.kind in OUT) {
      val share = if (u != null && held > 0) min(u / held, 1.0) else null
      val out = if (share != null) cost * share else min(f.amount, cost)
      cost -= out
      realised += f.amount - out
      if (u != null) {
        held = max(0.0, held - u)
        hasUnits = true
        price = f.amount / u
        priceAt = f.date
      }
      after += CashFlow(-f.amount, f.date)
    } else if (f.kind == "valuation") {
      base = CashFlow(f.amount, f.date)
      after = mutableListOf()
      if (u != null) {
        price = f.amount / u
        priceAt = f.date
      }
    } else income += f.amount
  }
  if (abs(cost) < 0.005) cost = 0.0

  val countUnits = units && hasUnits
  val lp = if (live != null && live.price > 0) live else null
  val p = lp?.price ?: price
  val value: Double
  val basis: String
  val asOf: Long?
  if (countUnits && p != null) {
    value = held * p
    basis = "price"
    asOf = lp?.at ?: priceAt
  } else if (rate != null && rate != 0.0 && compounding != null && compounding != "none") {
    val end = if (maturity != null && maturity != 0L) min(now, maturity) else now
    val items = if (base != null) listOf(base) + after else after
    value = items.sumOf { it.amount * growth(rate, compounding, it.date, end) }
    basis = "rate"
    asOf = now
  } else if (base != null) {
    value = base.amount + after.sumOf { it.amount }
    basis = "valuation"
    asOf = base.date
  } else {
    value = cost
    basis = "cost"
    asOf = null
  }
  return Holding(if (countUnits) held else null, cost, realised, income, max(0.0, value), if (countUnits) p else null, basis, asOf)
}

/**
 * Roughly what it's worth on its maturity date: today's money grown at the rate, plus the regular
 * payments still to come (`upcoming`, e.g. RD installments) grown from their own dates.
 */
fun maturityValue(flows: List<Flow>, rate: Double, compounding: Compounding, maturity: Long, upcoming: List<CashFlow> = emptyList()): Double {
  val future = upcoming.map { Flow("contribution", it.date, it.amount, null) }
  return holding(flows + future, units = false, rate = rate, compounding = compounding, maturity = maturity, now = maturity).value
}
