package com.pettagam.app.lib

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class HoldingTest {
  private fun d(y: Int, m: Int, day: Int) = localTime(y, m - 1, day)
  private val now = d(2026, 11, 7)
  private fun f(kind: String, date: Long, amount: Double, units: Double? = null) = Flow(kind, date, amount, units)

  @Test fun aSaleTakesOutItsShareOfTheCostTheRestIsRealisedGain() {
    // Buy 100 for ₹1,000, sell 50 for ₹1,500: ₹500 of cost leaves, ₹1,000 profit, 50 units left at ₹30.
    val h = holding(listOf(f("buy", d(2026, 1, 1), 1000.0, 100.0), f("sell", d(2026, 6, 1), 1500.0, 50.0)), units = true, now = now)
    assertEquals(listOf(50.0, 500.0, 1000.0, 1500.0, "price"), listOf(h.units, h.invested, h.realised, h.value, h.basis))
  }

  @Test fun averageCostAcrossBuysAtDifferentPrices() {
    val h = holding(listOf(f("buy", d(2026, 1, 1), 1000.0, 10.0), f("buy", d(2026, 2, 1), 2000.0, 10.0), f("sell", d(2026, 3, 1), 3000.0, 10.0)), units = true, now = now)
    // 20 units cost ₹3,000 (₹150 avg); selling 10 for ₹3,000 removes ₹1,500 of cost.
    assertEquals(listOf(10.0, 1500.0, 1500.0), listOf(h.units, h.invested, h.realised))
  }

  @Test fun sipContributionsCountUnitsALivePriceValuesThem() {
    val sip = listOf(f("contribution", d(2026, 1, 5), 5000.0, 50.0), f("contribution", d(2026, 2, 5), 5000.0, 45.5))
    val h = holding(sip, units = true, live = LivePrice(120.0, now), now = now)
    assertEquals(95.5, h.units!!, 0.0)
    assertEquals(95.5 * 120, h.value, 0.0)
    assertEquals(10000.0, h.invested, 0.0)
  }

  @Test fun removingAnEntryRemovesItsMoneyFromTheValueToo() {
    val kept = listOf(f("buy", d(2026, 1, 1), 50_000.0))
    assertEquals(60_000.0, holding(kept + f("buy", d(2026, 2, 1), 10_000.0), units = false, now = now).value, 0.0)
    assertEquals(50_000.0, holding(kept, units = false, now = now).value, 0.0)
  }

  @Test fun aValuationSetsTheValueMoneyAfterItMovesIt() {
    val h = holding(
      listOf(f("buy", d(2026, 1, 1), 100_000.0), f("valuation", d(2026, 6, 1), 112_000.0), f("buy", d(2026, 7, 1), 10_000.0), f("sell", d(2026, 8, 1), 5_000.0)),
      units = false, now = now,
    )
    assertEquals(listOf(117_000.0, "valuation", 105_000.0), listOf(h.value, h.basis, h.invested))
    // A valuation with units gives a price for unit holdings.
    val g = holding(listOf(f("buy", d(2026, 1, 1), 60_000.0, 10.0), f("valuation", d(2026, 9, 1), 75_000.0, 10.0)), units = true, now = now)
    assertEquals(listOf(7500.0, 75_000.0), listOf(g.price, g.value))
  }

  @Test fun fdGrowsLiveAtItsRateAndStopsAtMaturityAPayoutEmptiesItWithInterestRealised() {
    val fd = listOf(f("buy", d(2025, 11, 7), 100_000.0))
    val h = holding(fd, units = false, rate = 7.0, compounding = "quarterly", now = now)
    assertTrue(h.value.toString(), abs(h.value - 107_181) < 2) // 7% quarterly over 365 days
    val matured = holding(fd, units = false, rate = 7.0, compounding = "quarterly", maturity = d(2026, 5, 7), now = now)
    assertTrue(matured.value.toString(), matured.value < 103_600 && matured.value > 103_400)
    val paid = holding(fd + f("payout", d(2026, 11, 7), 107_186.0), units = false, rate = 7.0, compounding = "quarterly", now = now)
    assertEquals(listOf(0L, 0.0, 7186.0), listOf(Math.round(paid.value), paid.invested, paid.realised))
  }

  @Test fun rdEachInstallmentGrowsFromItsOwnDate() {
    val rd = listOf(f("contribution", d(2026, 9, 7), 5000.0), f("contribution", d(2026, 10, 7), 5000.0))
    val h = holding(rd, units = false, rate = 7.0, compounding = "quarterly", now = now)
    assertTrue(h.value.toString(), h.value > 10_000 && h.value < 10_100)
  }

  @Test fun dividendsAndInterestAreIncomeNotCostOrValue() {
    val h = holding(listOf(f("buy", d(2026, 1, 1), 1000.0, 10.0), f("dividend", d(2026, 5, 1), 40.0)), units = true, now = now)
    assertEquals(listOf(40.0, 1000.0, 1000.0), listOf(h.income, h.invested, h.value))
  }

  @Test fun everythingSoldNoUnitsNoValueGainRealised() {
    val h = holding(listOf(f("buy", d(2026, 1, 1), 1000.0, 10.0), f("sell", d(2026, 2, 1), 1200.0, 10.0)), units = true, now = now)
    assertEquals(listOf(0.0, 0.0, 0.0, 200.0), listOf(h.units, h.value, h.invested, h.realised))
  }

  @Test fun maturityValueAnRdWithInstallmentsStillToCome() {
    // 12 monthly ₹1,000 at 7% quarterly. Banks' RD formula M = R·((1+i)^n − 1)/(1 − (1+i)^(−1/3)), i = 1.75%, n = 4: ₹12,463.
    val first = d(2026, 1, 1)
    val paid = listOf(f("contribution", first, 1000.0))
    val upcoming = (0 until 11).map { CashFlow(1000.0, localTime(2026, it + 1, 1)) }
    val v = maturityValue(paid, rate = 7.0, compounding = "quarterly", maturity = d(2027, 1, 1), upcoming = upcoming)
    assertTrue(v.toString(), abs(v - 12_463) < 5)
  }

  @Test fun aPayoutThatSaysNoUnitsClosesTheHoldingExceptCapitalReturned() {
    val flows = listOf(f("buy", d(2026, 1, 1), 40_000.0, 1000.0), f("payout", d(2026, 6, 1), 50_000.0))
    val h = holding(flows, units = true, live = LivePrice(50.0, now), now = now)
    assertEquals(listOf(0.0, 0.0, 0.0, 10_000.0), listOf(h.units, h.value, h.invested, h.realised))
    val reit = holding(flows, units = true, live = LivePrice(50.0, now), now = now, payoutKeepsUnits = true)
    assertEquals(1000.0, reit.units!!, 0.0)
  }
}
