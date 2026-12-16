package com.pettagam.app.budget

import com.pettagam.app.lib.localTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BudgetTest {
  // November 2026: 30 days.
  private val start = localTime(2026, 10, 1)
  private val end = localTime(2026, 11, 1)
  private fun day(d: Int) = localTime(2026, 10, d, 12)

  @Test fun onTrackRemainingPerDayAndAPaceThatFits() {
    val s = budgetStatus(30000.0, 9000.0, start, end, day(10))
    assertEquals("ok", s.state)
    assertEquals(21000.0, s.remaining, 0.0)
    assertEquals(21, s.daysLeft)
    assertEquals(1000L, Math.round(s.perDay))
    assertEquals(27000.0, s.projected, 0.0)
    assertEquals(0.0, s.projectedOver, 0.0)
  }

  @Test fun nearEightyPercentUsedPaceWarnsOfTheOverspendToCome() {
    val s = budgetStatus(10000.0, 8500.0, start, end, day(15))
    assertEquals("near", s.state)
    assertEquals(7000.0, s.projectedOver, 0.0) // 8,500 / 15 days × 30 = 17,000
  }

  @Test fun overNoRemainingNoPerDayOverAmount() {
    val s = budgetStatus(5000.0, 6200.0, start, end, day(20))
    assertEquals("over", s.state)
    assertEquals(0.0, s.remaining, 0.0)
    assertEquals(1200.0, s.over, 0.0)
    assertEquals(0.0, s.perDay, 0.0)
    assertEquals(0.0, s.projectedOver, 0.0) // already over: say "over", not "will be over"
  }

  @Test fun earlyInTheMonthThePaceIsNotProjectedPastMonthsHaveNoDaysLeft() {
    assertEquals(4000.0, budgetStatus(30000.0, 4000.0, start, end, day(2)).projected, 0.0)
    val past = budgetStatus(30000.0, 31000.0, start, end, localTime(2026, 11, 15))
    assertEquals(0, past.daysLeft)
    assertEquals("over", past.state)
  }

  @Test fun crossedFiresOnceWhenASaveCrosses80OrHundredPercent() {
    assertEquals("near", crossed(10000.0, 7000.0, 8200.0))
    assertNull(crossed(10000.0, 8200.0, 9000.0))
    assertEquals("over", crossed(10000.0, 9500.0, 10200.0))
    assertEquals("over", crossed(10000.0, 7000.0, 12000.0))
    assertNull(crossed(10000.0, 10500.0, 11000.0))
  }
}
