package com.pettagam.app.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pettagam.app.ai.Figure
import com.pettagam.app.ai.Report
import com.pettagam.app.ai.ReportChart
import com.pettagam.app.ai.figureText
import com.pettagam.app.ai.monthBars
import com.pettagam.app.ai.pointColor
import com.pettagam.app.lib.money
import com.pettagam.app.theme.hex
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Card
import com.pettagam.app.ui.SectionTitle
import com.pettagam.app.ui.ShareBar
import com.pettagam.app.ui.Size
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant

/** Charts with something to draw; "shares" keeps only the positive parts (a negative share means nothing). */
private fun drawable(c: ReportChart) = if (c.type == "shares") c.copy(points = c.points.filter { it.value > 0 }) else c
private fun charts(r: Report) = r.charts.map(::drawable).filter { it.points.isNotEmpty() }

@Composable
private fun FigureStat(f: Figure, modifier: Modifier = Modifier) = Column(modifier, Arrangement.spacedBy(2.dp)) {
  Text(f.label, variant = Variant.Small, maxLines = 2)
  // fit: a crore-sized value still reads on one line in half a phone's width.
  Text(figureText(f), weight = 500, px = 17, tone = Tone.Default, tabular = true, fit = true)
  if (f.estimate) Text(
    "estimate", Modifier.background(theme.brassSoft, RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp),
    Variant.Caption, tone = Tone.Brass,
  )
}

@Composable
private fun FigureGrid(figures: List<Figure>) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp)) {
  for (pair in figures.chunked(2)) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp)) {
    FigureStat(pair[0], Modifier.weight(1f))
    if (pair.size > 1) FigureStat(pair[1], Modifier.weight(1f)) else Box(Modifier.weight(1f))
  }
}

@Composable
private fun ChartBody(c: ReportChart) {
  when {
    c.type == "shares" -> {
      val items = c.points.sortedByDescending { it.value }.mapIndexed { i, p ->
        RankedShareItem("$i", p.label, pointColor(p.color, i), p.icon ?: "pie", p.value)
      }
      RankedShares(items, items.sumOf { it.total })
    }
    c.type == "flow" -> CashFlowBars(c.points.map { MonthFlow(it.label, it.value2 ?: 0.0, it.value) })
    c.type == "bars" && monthBars(c) -> MonthSpendBars(c.points.map { MonthValue(it.label, it.value) })
    else -> {
      val max = c.points.maxOf { it.value }
      Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
        c.points.forEachIndexed { i, p -> ShareBar(p.label, p.value, max, hex(pointColor(p.color, i)), money(p.value)) }
      }
    }
  }
}

@Composable
private fun Bullets(items: List<String>) = Card(gap = 10.dp) {
  for (s in items) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    Box(Modifier.padding(top = 7.dp).size(5.dp).background(theme.fgSubtle, CircleShape))
    Text(s, Modifier.weight(1f), tone = Tone.Default)
  }
}

/** A report inside a chat: title, period, up to three figures, the first chart, and the way in. */
@Composable
fun ReportCard(report: Report, onOpen: () -> Unit) {
  val first = charts(report).firstOrNull()
  Card(gap = 12.dp, onPress = onOpen) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(report.title, variant = Variant.Heading, maxLines = 2)
      if (report.period.isNotBlank()) Text(report.period, variant = Variant.Small, maxLines = 1)
    }
    if (report.figures.isNotEmpty()) FigureGrid(report.figures.take(3))
    if (first != null) {
      Text(first.title, variant = Variant.Label, maxLines = 1)
      ChartBody(first)
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
      Text("Open report", Modifier.weight(1f), Variant.Small, weight = 500, tone = Tone.Primary)
      Icon("chevronRight", 14, theme.primary, 2.4f)
    }
  }
}

/** The whole report, as children of `Screen {}`. */
@Composable
fun ReportView(report: Report) {
  Column(Modifier.padding(horizontal = 2.dp, vertical = 4.dp), Arrangement.spacedBy(2.dp)) {
    Text(report.title, variant = Variant.Title)
    if (report.period.isNotBlank()) Text(report.period, variant = Variant.Muted)
  }
  if (report.figures.isNotEmpty()) Card(gap = 0.dp) { FigureGrid(report.figures) }
  for (c in charts(report)) Card(gap = 12.dp) {
    if (c.title.isNotBlank()) Text(c.title, variant = Variant.Heading, size = Size.Xl2, maxLines = 2)
    ChartBody(c)
  }
  if (report.findings.isNotEmpty()) {
    SectionTitle("What stands out", Modifier.padding(top = 8.dp))
    Bullets(report.findings)
  }
  if (report.suggestions.isNotEmpty()) {
    SectionTitle("What you could do", Modifier.padding(top = 8.dp))
    Bullets(report.suggestions)
  }
  Text("Figures come from your entries on this phone. Ones marked estimate were worked out by the AI.", Modifier.padding(horizontal = 4.dp, vertical = 8.dp), Variant.Caption)
}
