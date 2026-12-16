package com.pettagam.app.reports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.abs

class RecurringTest {
  private val DAY = 86_400_000L
  private val now = LocalDate.of(2026, 11, 6).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
  private fun ago(d: Double) = now - Math.round(d * DAY)
  private fun ago(d: Int) = now - d * DAY

  @Test fun findRecurringSteadyMonthlyAndYearlyPaymentsAreFoundIrregularOnesAreNot() {
    val pay = listOf(5, 35, 66, 96).map { Payment("Netflix", 649.0, ago(it)) } + // Netflix, monthly, steady
      listOf(2, 32, 63).map { Payment("rent ", 18000.0, ago(it)) } + // Rent, monthly, with a same-day retry
      Payment("Rent", 18000.0, ago(2) + 3600_000) +
      listOf(1, 3, 4, 11, 30, 31, 52).mapIndexed { i, d -> Payment("Swiggy", 300.0 + i * 40, ago(d)) } + // Swiggy: often, but no steady gap
      Payment("Amazon Prime", 1499.0, ago(20)) + // Prime, yearly
      Payment("Amazon Prime", 1499.0, ago(385)) +
      listOf(120, 150, 181).map { Payment("Gym", 1500.0, ago(it)) } // Gym: monthly but stopped four months ago
    val found = findRecurring(pay, now)
    assertEquals(
      listOf(
        listOf("rent", "monthly", 3), // the same-day retry "Rent" counts once
        listOf("Netflix", "monthly", 4),
        listOf("Amazon Prime", "yearly", 2),
      ),
      found.map { listOf(it.merchant, it.cadence, it.count) },
    )
    val prime = found[2]
    assertTrue(abs(prime.monthly - 1499.0 / 12) < 2)
    assertTrue(abs(found[1].next - ago(5 - 30.5)) < 2 * DAY)
  }

  @Test fun findRecurringAnAmountThatKeepsChangingIsNotASubscription() {
    val pay = listOf(10, 40, 70, 100).mapIndexed { i, d -> Payment("Amazon", listOf(200.0, 1800.0, 450.0, 3200.0)[i], ago(d)) }
    assertEquals(0, findRecurring(pay, now).size)
  }

  @Test fun findRecurringAPriceRiseOnTheLatestChargeIsFlagged() {
    val pay = listOf(96, 66, 35).map { Payment("Netflix", 649.0, ago(it)) } + Payment("Netflix", 799.0, ago(5))
    assertEquals(150.0, findRecurring(pay, now)[0].rise!!, 0.0)
    val steady = listOf(96, 66, 35, 5).map { Payment("Jio", 299.0, ago(it)) }
    assertNull(findRecurring(steady, now)[0].rise)
  }
}
