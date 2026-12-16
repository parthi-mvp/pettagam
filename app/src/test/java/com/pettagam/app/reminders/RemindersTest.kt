package com.pettagam.app.reminders

import com.pettagam.app.lib.localTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RemindersTest {
  private val now = localTime(2026, 10, 7, 12) // 7 Nov, noon
  private fun at(m: Int, d: Int, h: Int = 9) = localTime(2026, m - 1, d, h)
  private val prefs = ReminderPrefs(enabled = true, daysBefore = 2, hour = 9, bills = true)
  private val card = Due(key = "card-1", label = "HDFC bill", verb = "due", amount = 12340.4, date = localTime(2026, 10, 18), url = "/accounts")

  @Test fun aBillGetsAHeadsUpAndAnOnTheDayReminder() {
    val p = planReminders(listOf(card), prefs, now)
    assertEquals(listOf(at(11, 16), at(11, 18)), p.map { it.at })
    assertEquals("HDFC bill due in 2 days", p[0].title)
    assertEquals("HDFC bill due today", p[1].title)
    assertTrue(p[0].body, Regex("₹12,340 · pay by 18 Nov").containsMatchIn(p[0].body))
  }

  @Test fun pastTimesAreDroppedOffMeansNothingExpectedBillsFollowTheirSwitch() {
    // Due tomorrow: the 2-days-before time has passed, the on-the-day one hasn't.
    val soon = card.copy(date = localTime(2026, 10, 8))
    assertEquals(listOf("HDFC bill due today"), planReminders(listOf(soon), prefs, now).map { it.title })
    assertEquals(emptyList<Planned>(), planReminders(listOf(card), prefs.copy(enabled = false), now))
    val netflix = Due(key = "r-netflix", label = "Netflix", verb = "expected", amount = 649.0, date = localTime(2026, 10, 12), url = "/reports")
    assertEquals(listOf("Netflix expected in 2 days"), planReminders(listOf(netflix), prefs, now).map { it.title })
    assertEquals(emptyList<Planned>(), planReminders(listOf(netflix), prefs.copy(bills = false), now))
  }

  @Test fun sameDayLeadGivesOneReminderBeyondTheHorizonGivesNoneSoonestFirst() {
    assertEquals(1, planReminders(listOf(card), prefs.copy(daysBefore = 0), now).size)
    assertEquals(emptyList<Planned>(), planReminders(listOf(card.copy(date = localTime(2027, 2, 1))), prefs, now))
    val early = card.copy(key = "loan", date = localTime(2026, 10, 10))
    val p = planReminders(listOf(card, early), prefs, now)
    assertEquals(listOf("loan:2", "loan:0", "card-1:2", "card-1:0"), p.map { it.id })
  }

  @Test fun aMaturityGetsAWeeksNoticeAndOneOnTheDayWhateverTheBillLeadTime() {
    val fd = Due(key = "mat-1", label = "SBI FD", verb = "matures", amount = 107181.0, date = localTime(2026, 10, 30), url = "/investment/1")
    val p = planReminders(listOf(fd), prefs.copy(daysBefore = 1), now)
    assertEquals(listOf("SBI FD matures in 7 days", "SBI FD matures today"), p.map { it.title })
    assertTrue(p[0].body, Regex("≈ ₹1,07,181 · on 30 Nov").containsMatchIn(p[0].body))
  }
}
