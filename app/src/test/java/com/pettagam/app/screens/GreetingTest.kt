package com.pettagam.app.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class GreetingTest {
  @Test fun followsTheClock() {
    assertEquals(listOf("Good evening", "Good morning", "Good morning", "Good afternoon", "Good evening"), listOf(4, 5, 11, 12, 17).map(::greeting))
  }
}
