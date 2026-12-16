package com.pettagam.app.lib

import org.junit.Assert.assertEquals
import org.junit.Test

class ScheduleTest {
  private fun d(y: Int, m: Int, day: Int) = localTime(y, m - 1, day)

  @Test fun addMonthsKeepsTheDayOrTheMonthsLastDay() {
    assertEquals(d(2026, 2, 28), addMonths(d(2026, 1, 31), 1))
    assertEquals(d(2026, 3, 31), addMonths(d(2026, 1, 31), 2))
    assertEquals(d(2027, 2, 5), addMonths(d(2026, 11, 5), 3))
  }

  @Test fun nextDueRollsAPastDateForwardByTheFrequencyTodayCounts() {
    val sip = Schedule(5000.0, 1, d(2026, 1, 5))
    assertEquals(d(2026, 12, 5), nextDue(sip, d(2026, 11, 7)))
    assertEquals(d(2026, 11, 5), nextDue(sip, d(2026, 11, 5)))
    val premium = Schedule(12000.0, 12, d(2024, 3, 15))
    assertEquals(d(2027, 3, 15), nextDue(premium, d(2026, 11, 7)))
    // Rolling from the stored date, not the clamped one: 31st stays the 31st where it exists.
    assertEquals(d(2026, 3, 31), nextDue(Schedule(1.0, 1, d(2026, 1, 31)), d(2026, 3, 2)))
  }

  @Test fun dueDatesListsTheInstallmentsInAWindow() {
    val rd = Schedule(2000.0, 1, d(2026, 11, 10))
    assertEquals(listOf(d(2026, 11, 10), d(2026, 12, 10), d(2027, 1, 10), d(2027, 2, 10)), dueDates(rd, d(2026, 11, 7), d(2027, 2, 10)))
    assertEquals(emptyList<Long>(), dueDates(rd, d(2026, 11, 7), d(2026, 11, 9)))
  }

  @Test fun dueDatesOnThe31stDoesntDriftAfterAShortMonth() {
    val s = Schedule(1.0, 1, d(2026, 1, 31))
    assertEquals(listOf(d(2026, 2, 28), d(2026, 3, 31), d(2026, 4, 30)), dueDates(s, d(2026, 2, 1), d(2026, 4, 30)))
  }
}
