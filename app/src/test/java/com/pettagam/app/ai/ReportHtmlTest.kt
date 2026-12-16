package com.pettagam.app.ai

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportHtmlTest {
  private val report = Report(
    id = "r1", title = "<script>alert(1)</script> Spending", period = "Nov 2026 & Dec 2026", createdAt = 1_765_000_000_000L,
    figures = listOf(Figure("Spent", 123456.0), Figure("Entries", 42.0, "count"), Figure("Savings rate", 12.345, "percent", estimate = true)),
    charts = listOf(
      ReportChart("Where it went", "shares", listOf(ReportPoint("<img src=x onerror=alert(1)>", 900.0, color = "red;background:url(http://x)"), ReportPoint("Food", 100.0, color = "#E4572E", icon = "bag"))),
      ReportChart("In and out", "flow", listOf(ReportPoint("Nov", 500.0, value2 = 800.0))),
      ReportChart("Empty", "bars", emptyList()),
    ),
    findings = listOf("Fuel \"doubled\""), suggestions = listOf("Cut <b>takeout</b>"),
  )

  @Test fun reportHtmlEscapesMarkupAndIncludesFigures() {
    val h = reportHtml(report)
    assertFalse(h.contains("<script"))
    assertFalse(h.contains("<img"))
    assertFalse(h.contains("<b>"))
    assertFalse(h.contains("url(http"))
    assertTrue(h.contains("&lt;script&gt;alert(1)&lt;/script&gt; Spending"))
    assertTrue(h.contains("Nov 2026 &amp; Dec 2026"))
    assertTrue(h.contains("Fuel &quot;doubled&quot;"))
    assertTrue(h.contains("₹1,23,456"))
    assertTrue(h.contains(">42<"))
    assertTrue(h.contains("12.3%"))
    assertTrue(h.contains("class=\"est\">estimate"))
    assertTrue(h.contains("#E4572E"))
    assertTrue(h.contains("₹300")) // flow: kept = 800 − 500
  }

  @Test fun reportJsonRoundTrip() {
    assertEquals(report, reportOf(JSONObject(report.toJson().toString())))
  }
}

class AnswerTest {
  @Test fun hiddenLinesAreReadAndRemoved() {
    val a = parseAnswer("You spent less.\nFood fell most.\n\n**CARDS:** r2, r4\nNEXT: Why did food fall? | \"Show October\"")
    assertEquals("You spent less.\nFood fell most.", a.text)
    assertEquals(listOf("r2", "r4"), a.cards)
    assertEquals(listOf("Why did food fall?", "Show October"), a.next)
    assertEquals(emptyList<String>(), parseAnswer("Hi\nCARDS: none").cards)
    assertEquals(null, parseAnswer("Your cards: HDFC and ICICI.").cards)
    assertEquals("Your cards: HDFC and ICICI.", parseAnswer("Your cards: HDFC and ICICI.").text)
  }
}
