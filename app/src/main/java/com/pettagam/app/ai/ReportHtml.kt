package com.pettagam.app.ai

import com.pettagam.app.lib.dayMonth
import com.pettagam.app.lib.enIN
import com.pettagam.app.lib.money
import com.pettagam.app.lib.toFixed
import com.pettagam.app.theme.SERIES_COLORS
import java.util.Locale

/** A figure's value by its unit: rupees, a count (en-IN grouping) or a percent with one decimal. */
internal fun figureText(f: Figure): String = when (f.unit) {
  "count" -> enIN(f.value, 0, 1)
  "percent" -> "${toFixed(f.value, 1)}%"
  else -> money(f.value)
}

private val HEX = Regex("^#([0-9a-fA-F]{6}|[0-9a-fA-F]{8})$")

/** The point's own "#hex" if it is one (it comes from the AI), else the series colour for its place. */
internal fun pointColor(color: String?, i: Int): String = color?.takeIf { HEX.matches(it) } ?: SERIES_COLORS[i % SERIES_COLORS.size]

private val MONTH_LABEL = Regex("^(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\.?( '?\\d{2,4})?$", RegexOption.IGNORE_CASE)

/** "bars" draw as month columns only when every label is a month and there are at most 12; else as ranked rows. */
internal fun monthBars(c: ReportChart) = c.points.size <= 12 && c.points.all { MONTH_LABEL.matches(it.label.trim()) }

private fun esc(s: String?) =
  (s ?: "").replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;")

private fun chartHtml(c: ReportChart): String {
  if (c.points.isEmpty()) return ""
  val head = "<h2>${esc(c.title)}</h2>"
  if (c.type == "flow") {
    return head + "<table><tr><th>Month</th><th class=\"num\">Money in</th><th class=\"num\">Spent</th><th class=\"num\">Kept</th></tr>" +
      c.points.joinToString("") { p ->
        val inn = p.value2 ?: 0.0
        "<tr><td>${esc(p.label)}</td><td class=\"num\">${esc(money(inn))}</td><td class=\"num\">${esc(money(p.value))}</td><td class=\"num\">${esc(money(inn - p.value))}</td></tr>"
      } + "</table>"
  }
  val pts = if (c.type == "shares") c.points.sortedByDescending { it.value } else c.points
  val max = pts.maxOf { it.value }
  val total = pts.sumOf { maxOf(0.0, it.value) }
  return head + "<table>" + pts.withIndex().joinToString("") { (i, p) ->
    val w = if (max > 0) (p.value / max * 100).coerceIn(0.0, 100.0) else 0.0
    val share = if (c.type == "shares" && total > 0) " <span class=\"muted\">${Math.round(p.value / total * 100)}%</span>" else ""
    "<tr><td class=\"lbl\">${esc(p.label)}</td><td class=\"barcell\"><div class=\"track\"><div class=\"bar\" style=\"width:${String.format(Locale.US, "%.1f", w)}%;background:${pointColor(p.color, i)}\"></div></div></td>" +
      "<td class=\"num\">${esc(money(p.value))}$share</td></tr>"
  } + "</table>"
}

/** The report as a printable A4 page, in the statement's style. Every string from the AI is escaped; no scripts, nothing loaded. */
fun reportHtml(report: Report): String {
  val figs = if (report.figures.isEmpty()) "" else "<div class=\"figs\">" + report.figures.joinToString("") { f ->
    "<div class=\"fig\"><div class=\"muted\">${esc(f.label)}</div><div class=\"val\">${esc(figureText(f))}</div>" +
      (if (f.estimate) "<div class=\"est\">estimate</div>" else "") + "</div>"
  } + "</div>"
  fun list(title: String, items: List<String>) = if (items.isEmpty()) "" else "<h2>$title</h2><ul>" + items.joinToString("") { "<li>${esc(it)}</li>" } + "</ul>"
  return """<!DOCTYPE html><html><head><meta charset="utf-8">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'"><style>
  @page { margin: 18mm 14mm; }
  body { font-family: -apple-system, Roboto, 'Noto Sans', sans-serif; color: #1b1f1e; font-size: 10.5px; }
  h1 { font-size: 18px; font-weight: 500; margin: 0 0 2px; overflow-wrap: anywhere; } h2 { font-size: 12px; font-weight: 500; margin: 18px 0 6px; overflow-wrap: anywhere; }
  .muted { color: #6b7672; } .num { text-align: right; font-variant-numeric: tabular-nums; white-space: nowrap; }
  table { width: 100%; border-collapse: collapse; } td, th { padding: 4px 6px; border-bottom: 0.5px solid #dfe3e1; vertical-align: middle; }
  th { text-align: left; font-weight: 500; color: #6b7672; } tr, .fig, li { page-break-inside: avoid; }
  .lbl { width: 38%; overflow-wrap: anywhere; } .barcell { width: 40%; }
  .track { height: 6px; background: #eef1ec; border-radius: 3px; } .bar { height: 6px; border-radius: 3px; }
  .figs { display: grid; grid-template-columns: 1fr 1fr; gap: 10px 24px; margin-top: 14px; }
  .fig .val { font-size: 15px; font-weight: 500; font-variant-numeric: tabular-nums; overflow-wrap: anywhere; }
  .est { display: inline-block; margin-top: 2px; font-size: 9px; color: #8a6420; background: #f6ebd3; border-radius: 4px; padding: 0 4px; }
  ul { margin: 0; padding-left: 16px; } li { margin: 3px 0; overflow-wrap: anywhere; }
  .foot { margin-top: 22px; font-size: 9px; }
</style></head><body>
<h1>${esc(report.title)}</h1>
<div class="muted">${esc(report.period)} · made ${esc(dayMonth(report.createdAt, true))}</div>
$figs
${report.charts.joinToString("") { chartHtml(it) }}
${list("What stands out", report.findings)}
${list("What you could do", report.suggestions)}
<div class="muted foot">Figures come from your entries on this phone. Ones marked estimate were worked out by the AI.</div>
</body></html>"""
}
