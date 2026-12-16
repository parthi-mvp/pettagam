package com.pettagam.app.security

import org.junit.Assert.assertEquals
import org.junit.Test

class LockRuleTest {
  @Test fun relocksOnlyWhenOnAwayAndPastTheDelay() {
    val t = 1_000_000L
    assertEquals(false, shouldLock(true, 60, t, t + 59_999)) // just under a minute
    assertEquals(true, shouldLock(true, 60, t, t + 60_000)) // exactly the delay
    assertEquals(true, shouldLock(true, 0, t, t)) // "Immediately"
    assertEquals(false, shouldLock(false, 0, t, t + 3_600_000)) // lock off
    assertEquals(false, shouldLock(true, 0, null, t)) // never went to the background
  }
}
