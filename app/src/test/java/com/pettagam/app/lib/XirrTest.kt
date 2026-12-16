package com.pettagam.app.lib

import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.abs

class XirrTest {
  private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
  private fun near(a: Double?, b: Double, tol: Double = 1e-4) = assertTrue("$a vs $b", a != null && abs(a - b) < tol)

  @Test fun oneLumpSumTenThousandToElevenThousandInExactlyAYearIsTenPercent() {
    near(xirr(listOf(CashFlow(-10_000.0, d(2025, 1, 1)), CashFlow(11_000.0, d(2026, 1, 1)))), 0.1)
  }

  @Test fun matchesTheSpreadsheetXirrForAnUnevenSeries() {
    // Excel's documented example: XIRR = 37.34%.
    val flows = listOf(
      CashFlow(-10_000.0, d(2008, 1, 1)),
      CashFlow(2_750.0, d(2008, 3, 1)),
      CashFlow(4_250.0, d(2008, 10, 30)),
      CashFlow(3_250.0, d(2009, 2, 15)),
      CashFlow(2_750.0, d(2009, 4, 1)),
    )
    near(xirr(flows), 0.373362535, 1e-5)
  }

  @Test fun aSipThatEndsWhereItStartedIsAboutZeroALossIsNegative() {
    val sip = (0 until 12).map { CashFlow(-1000.0, d(2025, it + 1, 5)) }
    near(xirr(sip + CashFlow(12_000.0, d(2026, 1, 5))), 0.0, 1e-6)
    val r = xirr(sip + CashFlow(11_000.0, d(2026, 1, 5)))
    assertTrue(r != null && r < 0)
  }

  @Test fun nothingToWorkOutOnlyMoneyInTooShortOrEmpty() {
    assertNull(xirr(listOf(CashFlow(-1000.0, d(2025, 1, 1)))))
    assertNull(xirr(listOf(CashFlow(-1000.0, d(2025, 1, 1)), CashFlow(-500.0, d(2025, 6, 1)))))
    assertNull(xirr(listOf(CashFlow(-1000.0, d(2025, 1, 1)), CashFlow(1100.0, d(2025, 2, 1))), 180))
    assertNull(xirr(emptyList()))
  }
}
