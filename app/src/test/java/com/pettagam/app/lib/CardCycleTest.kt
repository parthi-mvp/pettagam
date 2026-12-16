package com.pettagam.app.lib

import org.junit.Assert.assertEquals
import org.junit.Test

class CardCycleTest {
  private fun d(y: Int, m: Int, day: Int) = localTime(y, m - 1, day)

  @Test fun cardCyclesBeforeOnAndAfterTheStatementDay() {
    // Statement on the 12th. On 6 Nov the open cycle is 13 Oct – 12 Nov; the last one 13 Sep – 12 Oct.
    val a = cardCycles(12, localTime(2026, 10, 6))
    assertEquals(listOf(d(2026, 10, 13), d(2026, 11, 13), d(2026, 11, 12)), listOf(a.open.start, a.open.end, a.open.statement))
    assertEquals(listOf(d(2026, 9, 13), d(2026, 10, 13)), listOf(a.last.start, a.last.end))
    // On the statement day itself the cycle is still open (it closes at the end of the day).
    assertEquals(d(2026, 11, 12), cardCycles(12, localTime(2026, 10, 12, 18)).open.statement)
    // The day after, a new one opens.
    assertEquals(d(2026, 11, 13), cardCycles(12, localTime(2026, 10, 13)).open.start)
  }

  @Test fun cardCyclesA31stStatementDayInShortMonthsAndAcrossTheYearEnd() {
    val feb = cardCycles(31, localTime(2027, 1, 10))
    assertEquals(listOf(d(2027, 2, 1), d(2027, 2, 28)), listOf(feb.open.start, feb.open.statement))
    assertEquals(d(2027, 1, 1), feb.last.start)
    val jan = cardCycles(5, localTime(2027, 0, 20))
    assertEquals(listOf(d(2027, 1, 6), d(2027, 2, 5), d(2026, 12, 6)), listOf(jan.open.start, jan.open.statement, jan.last.start))
  }
}
