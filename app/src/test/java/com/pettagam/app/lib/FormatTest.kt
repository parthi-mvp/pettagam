package com.pettagam.app.lib

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FormatTest {
  @Test fun tidyNameCalmsAllCapsSmsMerchantsKeepsCodesAndMixedCase() {
    assertEquals("Crazy Sandwich", tidyName("CRAZY SANDWICH"))
    assertEquals("Kovarthanaa K T", tidyName("KOVARTHANAA K T"))
    assertEquals("PTM*Zomato Limited", tidyName("PTM*ZOMATO LIMITED"))
    assertEquals("Anthropic* Claude SUB", tidyName("ANTHROPIC* CLAUDE SUB"))
    assertEquals("SBI", tidyName("SBI"))
    assertEquals("Muhamad Shabeeb C T", tidyName("Muhamad Shabeeb C T"))
    assertEquals("swiggy@icici", tidyName("swiggy@icici"))
  }

  @Test fun moneyExactPaiseOnlyWhenPresent() {
    assertTrue(Regex("^₹8,500$").matches(moneyExact(8500.0)))
    assertTrue(Regex("^₹193\\.64$").matches(moneyExact(193.64)))
  }

  @Test fun dayLabelTodayYesterdayThenDates() {
    val now = localTime(2026, 10, 4, 15, 0)
    assertEquals("Today", dayLabel(localTime(2026, 10, 4, 1, 0), now))
    assertEquals("Yesterday", dayLabel(localTime(2026, 10, 3, 23, 0), now))
    assertTrue(dayLabel(localTime(2026, 10, 1), now).contains("1 Nov"))
    assertTrue(dayLabel(localTime(2025, 10, 1), now).contains("2025"))
  }

  @Test fun parseDateRealDatesParseImpossibleOnesAreRefused() {
    assertEquals(localTime(2026, 10, 5), parseDate("05/11/2026"))
    assertEquals(localTime(2026, 10, 5), parseDate("2026-11-05"))
    assertEquals(localTime(2028, 1, 29), parseDate("29/02/2028"))
    assertNull(parseDate("31/02/2026"))
    assertNull(parseDate("12/13/2026"))
    assertNull(parseDate("nope"))
  }
}
