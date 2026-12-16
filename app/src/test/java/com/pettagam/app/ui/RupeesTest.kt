package com.pettagam.app.ui

import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RupeesTest {
  @Test fun groupsInLakhs() {
    for ((raw, shown) in listOf("5" to "₹5", "999" to "₹999", "1000" to "₹1,000", "150000" to "₹1,50,000", "12345678" to "₹1,23,45,678", "1500.75" to "₹1,500.75", ".5" to "₹.5"))
      assertEquals(shown, groupRupees(raw).first)
    assertEquals("already grouped text is left alone", "₹1,50,000", groupRupees("1,50,000").first)
  }

  /** The cursor must stay legal and come back to where it was, or the text field crashes. */
  @Test fun cursorMapsBothWays() {
    for (raw in listOf("1", "1000", "150000", "12345678.25", "1,50,000", "0.5")) {
      val t = RupeeVisual.filter(AnnotatedString(raw))
      for (i in 0..raw.length) {
        val there = t.offsetMapping.originalToTransformed(i)
        assertTrue(there in 0..t.text.length)
        assertEquals("$raw @$i", i, t.offsetMapping.transformedToOriginal(there))
      }
      for (j in 0..t.text.length) assertTrue(t.offsetMapping.transformedToOriginal(j) in 0..raw.length)
    }
  }

  @Test fun onlyAnAmountCanBeTyped() {
    assertEquals("1500.50", amountText("₹1,500.5.0"))
    assertEquals("", amountText("abc"))
  }
}
