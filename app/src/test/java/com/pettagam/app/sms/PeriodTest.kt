package com.pettagam.app.sms

import com.pettagam.app.lib.localTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PeriodTest {
  private val now = localTime(2026, 10, 4, 15, 30) // 4 Nov 2026, 3:30 pm
  private fun at(y: Int, m: Int, d: Int, h: Int = 0) = localTime(y, m, d, h)

  @Test fun sinceLastImportNeedsAPreviousImport() {
    assertNull(periodRange("new", now, 0))
    assertEquals(Range(at(2026, 10, 1), now), periodRange("new", now, at(2026, 10, 1)))
  }

  @Test fun last7DaysCoversTodayAndTheSixDaysBeforeWholeDays() {
    val r = periodRange("7", now, 0)!!
    assertEquals(at(2026, 9, 29), r.from + 1)
    assertEquals(now, r.to)
  }

  @Test fun thisMonthAndLastMonth() {
    assertEquals(at(2026, 10, 1), periodRange("month", now, 0)!!.from + 1)
    val last = periodRange("lastMonth", now, 0)!!
    assertEquals(at(2026, 9, 1), last.from + 1)
    assertEquals(at(2026, 10, 1), last.to + 1)
    assertEquals("1 Oct – 31 Oct", rangeLabel(last, now))
  }

  @Test fun lastMonthInJanuaryReachesBackIntoThePreviousYear() {
    val jan = localTime(2027, 0, 10)
    val r = periodRange("lastMonth", jan, 0)!!
    assertEquals(at(2026, 11, 1), r.from + 1)
    assertEquals("1 Dec 2026 – 31 Dec 2026", rangeLabel(r, jan))
  }

  @Test fun customRangeWholeDaysNeverPastNowRejectsBadInput() {
    val r = periodRange("custom", now, 0, from = at(2026, 9, 10), to = at(2026, 9, 12))!!
    assertEquals(at(2026, 9, 10), r.from + 1)
    assertEquals(at(2026, 9, 13), r.to + 1)
    assertEquals(now, periodRange("custom", now, 0, from = at(2026, 10, 1), to = at(2026, 10, 30))!!.to)
    assertNull(periodRange("custom", now, 0, from = at(2026, 9, 12), to = at(2026, 9, 10)))
    assertNull(periodRange("custom", now, 0, from = null, to = at(2026, 9, 10)))
    assertEquals("10 Oct", rangeLabel(periodRange("custom", now, 0, from = at(2026, 9, 10), to = at(2026, 9, 10))!!, now))
  }
}
