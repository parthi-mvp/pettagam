package com.pettagam.app.lib

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TagsTest {
  @Test fun cleanTagTrimsDropsALeadingHashSqueezesSpaces() {
    assertEquals("Goa trip", cleanTag("  #Goa   trip "))
    assertNull(cleanTag("   "))
    assertEquals(30, cleanTag("x".repeat(50))?.length)
  }

  @Test fun tagsColumnRoundTripsAndDropsCaseInsensitiveDuplicates() {
    val col = tagsColumn(listOf("Goa trip", "goa TRIP", " Reimbursable ", ""))
    assertEquals(listOf("Goa trip", "Reimbursable"), parseTags(col))
    assertNull(tagsColumn(emptyList()))
  }

  @Test fun parseTagsSurvivesNullAndGarbage() {
    assertEquals(emptyList<String>(), parseTags(null))
    assertEquals(emptyList<String>(), parseTags("not json"))
    assertEquals(emptyList<String>(), parseTags("{\"a\":1}"))
    assertEquals(listOf("ok"), parseTags("[\"ok\", 3, \"\"]"))
  }

  @Test fun toggleTagAddsAndRemovesRegardlessOfCase() {
    assertEquals(listOf("Trip", "Office"), toggleTag(listOf("Trip"), "Office"))
    assertEquals(listOf("Trip"), toggleTag(listOf("Trip", "Office"), "office"))
  }

  @Test fun replaceTagRenamesMergesIntoAnExistingTagOrRemoves() {
    assertEquals(listOf("Office", "Goa 2026"), replaceTag(listOf("Goa", "Office"), "goa", "Goa 2026"))
    assertEquals(listOf("Trip"), replaceTag(listOf("Goa", "Trip"), "Goa", "trip"))
    assertEquals(listOf("Office"), replaceTag(listOf("Goa", "Office"), "Goa", null))
    assertEquals(listOf("Office"), replaceTag(listOf("Office"), "Goa", "Trip"))
  }

  @Test fun ruleTagsReadsTheWordingOfAMessage() {
    assertEquals(listOf("Tax saving"), ruleTags("Rs.12,500 debited towards LIC premium policy 1234"))
    assertEquals(listOf("Shared"), ruleTags("Paid via Splitwise to Ravi"))
    assertEquals(listOf("Business"), ruleTags("Tax invoice GSTIN 33AAA"))
    assertEquals(emptyList<String>(), ruleTags("Swiggy order 450"))
    assertEquals(emptyList<String>(), ruleTags("Policybazaar car insurance"))
  }

  @Test fun mergeHintsPutsHistoryFirstDropsDuplicatesAndPickedTagsCapsTheList() {
    assertEquals(listOf("Goa trip", "tax saving", "Shared"), mergeHints(listOf("Goa trip", "Office"), listOf("tax saving", "Shared"), listOf("office")))
    assertEquals(listOf("A", "B", "C", "D"), mergeHints(listOf("A", "B", "C", "D", "E"), emptyList(), emptyList(), 4))
    assertEquals(listOf("Shared"), mergeHints(listOf("Shared"), listOf("shared"), emptyList()))
  }

  @Test fun rankTagMatchesPrefixWordStartContainsThenTypos() {
    val tags = listOf("Office", "Goa trip", "Trip to Ooty", "Reimbursable", "Business")
    assertEquals(listOf("Trip to Ooty", "Goa trip"), rankTagMatches("tri", tags))
    assertEquals(listOf("Goa trip"), rankTagMatches("goa trp", tags))
    assertEquals(listOf("Reimbursable"), rankTagMatches("reimbursible", tags))
    assertEquals(emptyList<String>(), rankTagMatches("xyz", tags))
  }

  @Test fun closeTagSameLettersOrANearMissCountsAsTheExistingTag() {
    val tags = listOf("Goa trip", "Office", "Tax saving")
    assertEquals("Goa trip", closeTag("goa trip", tags))
    assertEquals("Goa trip", closeTag("Goa trp", tags))
    assertEquals("Tax saving", closeTag("Tax savng", tags))
    assertEquals("Office", closeTag("Ofice", tags))
    assertNull(closeTag("Ooty", tags))
    assertNull(closeTag("Gym", tags))
  }
}
