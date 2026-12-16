package com.pettagam.app.reports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StatementTest {
  private fun row(
    date: String = "2026-11-03", type: String = "expense", amount: Double = 450.0, account: String? = "HDFC", toAccount: String? = null,
    category: String? = "Food", merchant: String? = "Swiggy", note: String? = null, via: String? = "upi", tags: String = "",
  ) = ExportRow(date, type, amount, account, toAccount, category, merchant, note, via, tags)

  @Test fun toCsvQuotesCommasQuotesAndNewlinesAndDefusesSpreadsheetFormulas() {
    val csv = toCsv(listOf(row(merchant = "Ravi, \"Anna\" Stores", note = "line1\nline2"), row(merchant = "=HYPERLINK(\"x\")", amount = 12.5)))
    val lines = csv.split("\r\n")
    assertEquals("date,type,amount,account,to_account,category,merchant,note,via,tags", lines[0])
    assertTrue(csv.contains("\"Ravi, \"\"Anna\"\" Stores\""))
    assertTrue(csv.contains("\"line1\nline2\""))
    assertTrue(csv.contains("\"'=HYPERLINK(\"\"x\"\")\""))
    assertTrue(csv.contains(",12.5,"))
  }

  @Test fun statementHtmlTotalsInAndOutEscapesTextAndListsCategoriesBiggestFirst() {
    val out = statementHtml(
      listOf(row(amount = 300.0, category = "Travel"), row(amount = 700.0, merchant = "<script>x</script>"), row(type = "income", amount = 5000.0, category = "Salary", merchant = "Acme")),
      "November 2026",
    )
    assertFalse(out.contains("<script>x"))
    assertTrue(out.contains("&lt;script&gt;"))
    assertTrue(out.contains("₹5,000.00") && out.contains("₹1,000.00") && out.contains("₹4,000.00"))
    assertTrue(out.indexOf("<td>Food</td><td class=\"num\">₹700.00") < out.indexOf("<td>Travel</td><td class=\"num\">₹300.00"))
  }
}
