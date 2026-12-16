package com.pettagam.app.lib

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ChitTest {
  // ₹1,00,000 chit, 20 members × 20 months, ₹5,000 subscription, 5% commission, 18% GST on commission.
  private val p = chitPlan(
    ChitDetails().apply {
      chitValue = 100000.0
      months = 20
      installment = 5000.0
      auctions = listOf(ChitAuction(2, 25000.0), ChitAuction(3, 20000.0))
    },
  )!!
  private val DAY = 86_400_000L
  private fun near(a: Double, b: Double, eps: Double = 0.01) = assertTrue("$a ≈ $b", abs(a - b) < eps)

  @Test fun monthMathDividendGstShareNetInstallmentPrize() {
    assertEquals(5000.0, p.commission, 0.0)
    near(p.gstPerMember, 45.0) // 18% of 5,000 ÷ 20
    val m2 = monthMath(p, 25000.0)
    near(m2.dividend, 1000.0) // (25,000 − 5,000) ÷ 20
    near(m2.net, 4045.0) // 5,000 − 1,000 + 45
    assertEquals(75000.0, m2.prize, 0.0)
    near(monthMath(p, 3000.0).dividend, 0.0) // discount below commission → no dividend
  }

  @Test fun scheduleRecordedMonthsExactLaterMonthsUseLast3AverageLastMonthIsCommissionOnly() {
    val s = chitSchedule(p)
    assertEquals(25000.0, s[1].discount, 0.0)
    assertTrue(s[1].recorded)
    near(s[0].discount, 5000.0) // month 1 unrecorded, nothing before → commission
    near(s[3].discount, 22500.0) // average of months 2 and 3, the only ones recorded before month 4
    near(s[19].discount, 5000.0)
    assertEquals(95000.0, s[19].prize, 0.0)
  }

  @Test fun xirrTenPercentReturnVsTenPercentCost() {
    val r = chitXirr(listOf(CashFlow(-1000.0, 0), CashFlow(1100.0, 365 * DAY)))!!
    near(r.pct, 10.0, 1e-6)
    assertEquals("return", r.kind)
    val c = chitXirr(listOf(CashFlow(1000.0, 0), CashFlow(-1100.0, 365 * DAY)))!!
    near(c.pct, 10.0, 1e-6)
    assertEquals("cost", c.kind)
  }

  @Test fun summaryOpeningEntryCovering3InstallmentsNotPrized() {
    val start = localTime(2026, 0, 5)
    val s = chitSummary(p, listOf(CashEntry("contribution", 14000.0, start, 3.0)), start, localTime(2026, 3, 1))
    assertEquals(3, s.paidCount)
    assertFalse(s.prized)
    assertEquals(95000.0, s.finalPayout, 0.0)
    near(s.remainingDues, s.schedule.drop(3).sumOf { it.net })
    near(s.result, 95000 - 14000 - s.remainingDues)
    assertEquals("return", s.rate?.kind)
  }

  @Test fun summaryPrizedMemberOwesTheRestResultAndCostAreConsistent() {
    val start = localTime(2026, 0, 5)
    val entries = listOf(
      CashEntry("contribution", 5045.0, start, 1.0),
      CashEntry("contribution", 4045.0, start + 31 * DAY, 1.0),
      CashEntry("payout", 75000.0, start + 31 * DAY, null),
    )
    val s = chitSummary(p, entries, start, start + 40 * DAY)
    assertTrue(s.prized)
    assertEquals(0.0, s.finalPayout, 0.0)
    assertTrue(s.result < 0) // paid more in total than the prize
    assertEquals("cost", s.rate?.kind)
  }

  @Test fun bidAdviceHigherDiscountCostsMoreMaxBidRespectsTheTarget() {
    val low = bidCostPct(p, 4, 10000.0)!!
    val high = bidCostPct(p, 4, 30000.0)!!
    assertTrue(high > low)
    val max = maxDiscountFor(p, 4, 12.0)!!
    assertTrue(bidCostPct(p, 4, max)!! <= 12.01)
    assertTrue(bidCostPct(p, 4, max + 500)!! > 12)
    assertNull(bidCostPct(p, 20, 5000.0)) // last month: nothing to bid for
    assertTrue(waitReturnPct(p, 4)!! > 0)
  }
}
