package com.pettagam.app.lib

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class LoanTest {
  @Test fun payoffATextbookEmiEndsOnTimeWithTheTextbookInterest() {
    // ₹10,00,000 at 9% for 20 years: EMI ₹8,997.26, interest ≈ ₹11,59,342.
    val p = payoff(1_000_000.0, 9.0, 8997.26)!!
    assertEquals(240, p.months)
    assertTrue(p.interest.toString(), abs(p.interest - 1_159_342) < 50)
  }

  @Test fun payoffZeroRateAlreadyPaidAndAnEmiBelowTheInterest() {
    assertEquals(listOf(4, 0.0), listOf(payoff(10_000.0, 0.0, 3000.0)!!.months, payoff(10_000.0, 0.0, 3000.0)!!.interest))
    assertEquals(0, payoff(0.0, 9.0, 5000.0)!!.months)
    assertNull(payoff(1_000_000.0, 12.0, 10_000.0)) // interest alone is ₹10,000 a month
  }

  @Test fun prepaySavingsALumpSumShortensTheLoanAndSavesInterest() {
    val s = prepaySavings(1_000_000.0, 9.0, 8997.26, 100_000.0)!!
    assertTrue(s.months.toString(), s.months > 45 && s.months < 60)
    assertTrue(s.interest.toString(), s.interest > 200_000)
    assertEquals(PrepaySavings(0, 0.0), prepaySavings(1_000_000.0, 9.0, 8997.26, 0.0))
  }

  @Test fun nextMonthDayTodayCountsPastDaysRollToNextMonth31Clamps() {
    fun d(y: Int, m: Int, day: Int) = localTime(y, m - 1, day)
    assertEquals(d(2026, 11, 7), nextMonthDay(7, localTime(2026, 10, 7, 15)))
    assertEquals(d(2026, 12, 5), nextMonthDay(5, localTime(2026, 10, 7)))
    assertEquals(d(2027, 2, 28), nextMonthDay(31, localTime(2027, 1, 3)))
    assertEquals(d(2027, 1, 2), nextMonthDay(2, localTime(2026, 11, 20)))
  }

  @Test fun eachPaymentCoversItsInterestFirst() {
    fun emis(n: Int, every: Int = 1) = (0 until n).map { CashFlow(8997.26, localTime(2026, it * every, 5)) }
    // Textbook: after 12 EMIs on ₹10 lakh at 9% for 20 years, ₹9,81,237 is left.
    assertEquals(981_237.0, loanOwed(1_000_000.0, 9.0, emis(12)), 60.0)
    assertEquals("no payment here, no change", 1_000_000.0, loanOwed(1_000_000.0, 9.0, emptyList()), 0.0)
    assertEquals("a gap counts as one month", loanOwed(1_000_000.0, 9.0, emis(2)), loanOwed(1_000_000.0, 9.0, emis(2, 6)), 0.01)
    assertEquals("money taken adds up", 1_100_000.0, loanOwed(1_000_000.0, 9.0, listOf(CashFlow(-100_000.0, 0))), 0.0)
  }
}
