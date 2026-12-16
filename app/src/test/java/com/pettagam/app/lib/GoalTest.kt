package com.pettagam.app.lib

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GoalTest {
  private val now = localTime(2026, 10, 7)

  @Test fun goalProgressPerMonthToReachADatedGoal() {
    val g = goalProgress(40_000.0, 10_000.0, localTime(2027, 2, 7), now) // 7 Mar: 4 months
    assertEquals(listOf(30_000.0, 4, 7500.0, false), listOf(g.left, g.monthsLeft, g.perMonth, g.late))
    assertEquals(3, goalProgress(40_000.0, 10_000.0, localTime(2027, 2, 6), now).monthsLeft)
    assertEquals(0.25, g.share, 0.0)
  }

  @Test fun goalProgressReachedNoDateThisMonthAndOverdue() {
    assertEquals(listOf(0.0, 1.0), listOf(goalProgress(1000.0, 1500.0, null, now).left, goalProgress(1000.0, 1500.0, null, now).share))
    assertNull(goalProgress(1000.0, 100.0, null, now).perMonth)
    assertEquals(900.0, goalProgress(1000.0, 100.0, localTime(2026, 10, 20), now).perMonth!!, 0.0)
    val late = goalProgress(1000.0, 100.0, localTime(2026, 9, 1), now)
    assertEquals(listOf(true, null), listOf(late.late, late.perMonth))
    assertEquals(0.0, goalProgress(1000.0, -50.0, null, now).saved, 0.0)
  }
}
