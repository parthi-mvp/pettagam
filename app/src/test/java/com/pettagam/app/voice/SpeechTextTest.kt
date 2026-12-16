package com.pettagam.app.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechTextTest {
  @Test fun markdownBulletsMoneyAndPercentages() {
    val md = """
      ## October food
      **Total:** ₹1,23,456 spent
      - Swiggy ₹12,000
      * Zomato _mostly_ dinners
      1. [Groceries](app://x) up 12.5% 🎉
    """.trimIndent()
    assertEquals(
      "October food. Total: 1 lakh 23 thousand 456 rupees spent. Swiggy 12 thousand rupees. Zomato mostly dinners. Groceries up 12.5 percent.",
      speechText(md),
    )
  }

  @Test fun signsPaiseShortUnitsAndTables() {
    assertEquals(
      "Spent minus 2 thousand 500 rupees 50 paise (minus 3 percent) vs 1 rupee and 2.5 lakh rupees, 3 crore rupees. 10-15 percent.",
      speechText("Spent -₹2,500.50 (−3%) vs ₹1 and ₹2.5L, ₹3 Cr.\n10-15%"),
    )
    assertEquals("Category, Amount. Food, 500 rupees.", speechText("| Category | Amount |\n|---|---|\n| Food | ₹500 |"))
    assertEquals("123456 ரூபாய் செலவு, 12 சதவீதம் அதிகம்.", speechText("₹1,23,456 செலவு, 12% அதிகம்", "ta"))
    assertEquals("25 crore 4 lakh 7", indianWords(250_400_007))
  }

  @Test fun chunksFitTheLimitAndBreakAtSentences() {
    val chunks = speechChunks("One two. Three four five. Six.", 12)
    assertEquals(listOf("One two.", "Three four", "five. Six."), chunks)
    assertTrue(chunks.all { it.length <= 12 })
    assertEquals(emptyList<String>(), speechChunks("", 100))
  }
}
