package com.pettagam.app.reports

import com.pettagam.app.lib.dateLabel
import com.pettagam.app.lib.dayMonth
import com.pettagam.app.lib.enIN
import com.pettagam.app.lib.localTime
import kotlin.math.abs

// CSV and printable statement for an export (unit-tested in StatementTest).

data class ExportRow(
  /** YYYY-MM-DD, local */
  val date: String,
  /** "expense" | "income" | "transfer" */
  val type: String,
  val amount: Double,
  val account: String?,
  val toAccount: String?,
  val category: String?,
  val merchant: String?,
  val note: String?,
  val via: String?,
  /** "Goa trip; Reimbursable" */
  val tags: String,
)

private val COLS = listOf("date", "type", "amount", "account", "to_account", "category", "merchant", "note", "via", "tags")

private fun ExportRow.col(c: String): Any? = when (c) {
  "date" -> date
  "type" -> type
  "amount" -> amount
  "account" -> account
  "to_account" -> toAccount
  "category" -> category
  "merchant" -> merchant
  "note" -> note
  "via" -> via
  else -> tags
}

/** JS String(n): 450, not 450.0. */
private fun jsNumber(n: Double) = if (n == Math.floor(n) && abs(n) < 1e15) n.toLong().toString() else n.toString()

private val FORMULA = Regex("^[=+\\-@\\t\\r]")
private val NEEDS_QUOTES = Regex("[\",\\n\\r]")

/** Spreadsheet-safe CSV: quotes where needed, and a leading ' on text Excel would run as a formula. */
fun toCsv(rows: List<ExportRow>): String {
  fun esc(v: Any?): String {
    var s = when (v) {
      null -> ""
      is Double -> jsNumber(v)
      else -> v.toString()
    }
    if (v is String && FORMULA.containsMatchIn(s)) s = "'$s"
    return if (NEEDS_QUOTES.containsMatchIn(s)) "\"${s.replace("\"", "\"\"")}\"" else s
  }
  return (listOf(COLS.joinToString(",")) + rows.map { r -> COLS.joinToString(",") { esc(r.col(it)) } }).joinToString("\r\n") + "\r\n"
}

private fun html(s: String?) =
  (s ?: "").replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;")

private fun rupees(n: Double) = "₹${enIN(n, 2, 2)}"

private fun shortDate(d: String): String {
  val (y, m, day) = d.split("-").map { it.toInt() }
  return dateLabel(localTime(y, m - 1, day))
}

/** A plain A4 statement: totals, spending by category, then every entry. */
fun statementHtml(rows: List<ExportRow>, title: String, generatedAt: Long = System.currentTimeMillis()): String {
  val income = rows.filter { it.type == "income" }.sumOf { it.amount }
  val expense = rows.filter { it.type == "expense" }.sumOf { it.amount }
  val byCat = LinkedHashMap<String, Double>()
  for (r in rows) if (r.type == "expense") byCat[r.category ?: "Uncategorised"] = (byCat[r.category ?: "Uncategorised"] ?: 0.0) + r.amount
  val cats = byCat.entries.sortedByDescending { it.value }
  fun sign(r: ExportRow) = if (r.type == "income") "+" else if (r.type == "expense") "−" else ""
  val catTable = if (cats.isNotEmpty()) {
    "<h2>Spending by category</h2><table><tr><th>Category</th><th class=\"num\">Amount</th><th class=\"num\">Share</th></tr>" +
      cats.joinToString("") { (c, v) ->
        "<tr><td>${html(c)}</td><td class=\"num\">${rupees(v)}</td><td class=\"num\">${if (expense != 0.0) Math.round(v / expense * 100) else 0}%</td></tr>"
      } + "</table>"
  } else ""
  val entries = rows.joinToString("") { r ->
    "<tr><td style=\"white-space:nowrap\">${shortDate(r.date)}</td><td>${html(r.merchant ?: if (r.type == "transfer") "To ${r.toAccount ?: "another account"}" else "")}" +
      (if (!r.note.isNullOrEmpty()) "<div class=\"muted\">${html(r.note)}</div>" else "") +
      "</td><td>${html(if (r.type == "transfer") "Transfer" else r.category)}</td><td>${html(r.account)}</td><td class=\"num\">${sign(r)}${rupees(r.amount)}</td></tr>"
  }
  return """<!DOCTYPE html><html><head><meta charset="utf-8"><style>
  @page { margin: 18mm 14mm; }
  body { font-family: -apple-system, Roboto, 'Noto Sans', sans-serif; color: #1b1f1e; font-size: 10.5px; }
  h1 { font-size: 18px; font-weight: 500; margin: 0 0 2px; } h2 { font-size: 12px; font-weight: 500; margin: 18px 0 6px; }
  .muted { color: #6b7672; } .num { text-align: right; font-variant-numeric: tabular-nums; white-space: nowrap; }
  table { width: 100%; border-collapse: collapse; } td, th { padding: 4px 6px; border-bottom: 0.5px solid #dfe3e1; vertical-align: top; }
  th { text-align: left; font-weight: 500; color: #6b7672; } .totals td { border: none; padding: 2px 0; font-size: 12px; }
  tr { page-break-inside: avoid; }
</style></head><body>
<h1>Pettagam statement</h1>
<div class="muted">${html(title)} · made ${html(dayMonth(generatedAt, true))} · ${rows.size} entries</div>
<h2>Summary</h2>
<table class="totals" style="width:auto">
<tr><td>Money in</td><td class="num" style="padding-left:24px">${rupees(income)}</td></tr>
<tr><td>Money out</td><td class="num" style="padding-left:24px">${rupees(expense)}</td></tr>
<tr><td>Kept</td><td class="num" style="padding-left:24px">${if (income - expense < 0) "−" else ""}${rupees(abs(income - expense))}</td></tr>
</table>
$catTable
<h2>Entries</h2>
<table><tr><th>Date</th><th>Details</th><th>Category</th><th>Account</th><th class="num">Amount</th></tr>$entries</table>
</body></html>"""
}
