package com.pettagam.app.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.pettagam.app.lib.money
import com.pettagam.app.lib.moneyExact
import com.pettagam.app.theme.hex
import com.pettagam.app.reports.CategorySlice
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.IconTile
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.pressable
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sqrt

private class Pt(val x: Float, val y: Float)

/** A smooth line through the points (Catmull-Rom as cubic Béziers), kept inside the plot's top and bottom. */
private fun smooth(pts: List<Pt>, top: Float, bottom: Float): Path {
  val d = Path()
  if (pts.isEmpty()) return d
  d.moveTo(pts[0].x, pts[0].y)
  fun clamp(y: Float) = minOf(bottom, maxOf(top, y))
  for (i in 0 until pts.size - 1) {
    val p0 = pts.getOrNull(i - 1) ?: pts[i]
    val p1 = pts[i]
    val p2 = pts[i + 1]
    val p3 = pts.getOrNull(i + 2) ?: p2
    d.cubicTo(p1.x + (p2.x - p0.x) / 6, clamp(p1.y + (p2.y - p0.y) / 6), p2.x - (p3.x - p1.x) / 6, clamp(p2.y - (p3.y - p1.y) / 6), p2.x, p2.y)
  }
  return d
}

private const val H = 148f
private const val PAD_TOP = 14f
private const val PAD_BOTTOM = 22f

/**
 * The Home's main chart: this month's running spend (accent line, soft fill, brass "today" marker)
 * against last month's (thin, light neutral line) and the monthly budget (hairline). Touch and drag to
 * read any day; the readout names both months, so colour is never the only key.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PaceChart(current: List<Double>, previous: List<Double>, days: Int, budget: Double? = null, monthLabel: String, previousLabel: String) {
  val density = LocalDensity.current.density
  var width by remember { mutableFloatStateOf(0f) } // dp
  var pick by remember { mutableStateOf<Int?>(null) }
  val c = theme
  val accent = c.primary
  val muted = c.fgMuted

  val prevShown = previous.take(days)
  val top = (listOf(1.0, budget ?: 0.0) + current + prevShown).max() * 1.08
  val plotBottom = H - PAD_BOTTOM
  fun x(i: Int) = if (days <= 1) 0f else i.toFloat() / (days - 1) * width
  fun y(v: Double) = plotBottom - (v / top).toFloat() * (plotBottom - PAD_TOP)
  val curPts = current.mapIndexed { i, v -> Pt(x(i), y(v)) }
  val prevPts = prevShown.mapIndexed { i, v -> Pt(x(i), y(v)) }
  val today = curPts.lastOrNull()

  fun scrub(px: Float) {
    if (width == 0f) return
    pick = ((px / density / width) * (days - 1)).roundToInt().coerceIn(0, maxOf(0, days - 1))
  }
  val pk = pick
  val pickCur = if (pk != null && pk < current.size) current[pk] else null
  val pickPrev = if (pk != null && pk < prevShown.size) prevShown[pk] else null
  val n = current.size
  val label = "$monthLabel spending so far ${money(current.lastOrNull() ?: 0.0)}; $previousLabel by the same day ${money(prevShown.getOrNull(n - 1) ?: 0.0)}" +
    if (budget != null && budget != 0.0) "; budget ${money(budget)}" else ""

  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
    Box(
      Modifier.fillMaxWidth().height(H.dp).onSizeChanged { width = it.width / density }
        .pointerInput(days) {
          // Holds the touch (a parent scroll doesn't take it) until release.
          awaitEachGesture {
            val down = awaitFirstDown()
            down.consume()
            scrub(down.position.x)
            while (true) {
              val e = awaitPointerEvent()
              val ch = e.changes.firstOrNull { it.id == down.id } ?: break
              if (!ch.pressed) break
              ch.consume()
              scrub(ch.position.x)
            }
            pick = null
          }
        }
        .semantics { contentDescription = label },
    ) {
      if (width > 0f) Canvas(Modifier.fillMaxSize()) {
        scale(density, pivot = Offset.Zero) {
          val curPath = smooth(curPts, PAD_TOP, plotBottom)
          // Recessive grid: three hairlines.
          for (f in listOf(0.33f, 0.66f, 1f)) {
            val gy = PAD_TOP + (plotBottom - PAD_TOP) * f
            drawLine(c.line, Offset(0f, gy), Offset(width, gy), 1f)
          }
          // Budget: a solid hairline with its label; last month: thinner and lighter than this month.
          if (budget != null && budget != 0.0) drawLine(c.fgSubtle, Offset(0f, y(budget)), Offset(width, y(budget)), 1f)
          drawPath(smooth(prevPts, PAD_TOP, plotBottom), muted.copy(alpha = 0.55f), style = Stroke(1.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
          if (today != null) {
            val area = smooth(curPts, PAD_TOP, plotBottom).apply {
              lineTo(today.x, plotBottom)
              lineTo(0f, plotBottom)
              close()
            }
            val b = area.getBounds()
            drawPath(area, Brush.verticalGradient(listOf(accent.copy(alpha = 0.18f), accent.copy(alpha = 0f)), b.top, b.bottom))
          }
          drawPath(curPath, accent, style = Stroke(2.25f, cap = StrokeCap.Round, join = StrokeJoin.Round))
          if (pk != null) drawLine(muted, Offset(x(pk), PAD_TOP), Offset(x(pk), plotBottom), 1f)
          if (pk != null && pickPrev != null) {
            drawCircle(muted, 4f, Offset(x(pk), y(pickPrev)))
            drawCircle(c.surface, 4f, Offset(x(pk), y(pickPrev)), style = Stroke(2f))
          }
          if (pk != null && pickCur != null) {
            drawCircle(accent, 4.5f, Offset(x(pk), y(pickCur)))
            drawCircle(c.surface, 4.5f, Offset(x(pk), y(pickCur)), style = Stroke(2f))
          }
          // Signature: the brass "today" marker at the end of this month's line.
          if (today != null && pk == null) {
            drawCircle(c.brass, 5f, Offset(today.x, today.y))
            drawCircle(c.surface, 5f, Offset(today.x, today.y), style = Stroke(2.5f))
          }
          drawRect(c.line, Offset(0f, plotBottom), androidx.compose.ui.geometry.Size(width, 1f))
        }
      }

      if (budget != null && budget != 0.0 && width > 0f) {
        Text("Budget ${money(budget)}", Modifier.align(Alignment.TopEnd).offset(y = maxOf(0f, y(budget) - 18).dp), Variant.Caption, tabular = true)
      }

      if (pk != null && width > 0f) {
        // Readout: the day, then each month by name and amount.
        Column(
          Modifier.offset(x = minOf(maxOf(0f, x(pk) - 64), width - 128).dp).width(128.dp).clip(RoundedCornerShape(10.dp)).background(c.surface)
            .border(1.dp, c.line, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
          Arrangement.spacedBy(2.dp),
        ) {
          Text("Day ${pk + 1}", variant = Variant.Caption)
          if (pickCur != null) Text("$monthLabel ${moneyExact(pickCur)}", variant = Variant.Small, weight = 600, tone = Tone.Default, tabular = true)
          if (pickPrev != null) Text("$previousLabel ${moneyExact(pickPrev)}", variant = Variant.Caption, tabular = true)
        }
      }

      Row(Modifier.align(Alignment.BottomStart).fillMaxWidth(), Arrangement.SpaceBetween) {
        Text("1", variant = Variant.Caption)
        Text(ceil(days / 2.0).toInt().toString(), variant = Variant.Caption)
        Text(days.toString(), variant = Variant.Caption)
      }
    }

    // Legend: line style + name, so the two months never rely on colour alone.
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
      LegendSwatch(accent, monthLabel)
      LegendSwatch(muted, previousLabel, light = true)
      Text("Drag to read a day", variant = Variant.Caption)
    }
  }
}

@Composable
private fun LegendSwatch(color: Color, label: String, light: Boolean = false) {
  Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
    Canvas(Modifier.size(18.dp, 4.dp)) {
      drawLine(color.copy(alpha = if (light) 0.55f else 1f), Offset(1.dp.toPx(), 2.dp.toPx()), Offset(17.dp.toPx(), 2.dp.toPx()), (if (light) 1.5f else 2.25f).dp.toPx(), StrokeCap.Round)
    }
    Text(label, variant = Variant.Caption, tone = Tone.Default)
  }
}

/** One row of [RankedShares]. color: "#hex". */
data class RankedShareItem(val key: String, val name: String, val color: String, val icon: String, val total: Double)

/** The five biggest categories, the rest folded into one "Other" row. */
fun topShares(slices: List<CategorySlice>): List<RankedShareItem> {
  val list = slices.filter { it.total > 0 }
  val top = list.take(5).map { RankedShareItem(it.id ?: it.name, it.name, it.color, categoryIcon(it.name, null, it.icon), it.total) }
  val rest = list.drop(5).sumOf { it.total }
  return if (rest > 0) top + RankedShareItem("other", "Other", "#8E8E93", "ms:category", rest) else top
}

private fun pct(part: Double, whole: Double) = if (whole == 0.0) 0 else (part / whole * 100).roundToInt()

/**
 * Where the month's money went, as a ranked list: icon, name, amount and share, with a thin bar in
 * the category's own colour. Secondary to the pace chart, so a different, quieter kind of figure.
 */
@Composable
fun RankedShares(items: List<RankedShareItem>, total: Double, onPress: (() -> Unit)? = null) {
  val fill = theme.fill
  val top = items.firstOrNull()?.total ?: 1.0
  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
    for (it in items) {
      val color = hex(it.color)
      Row(
        Modifier.fillMaxWidth().pressable(0.99f, label = "${it.name}, ${money(it.total)}, ${pct(it.total, total)}%") { onPress?.invoke() },
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
      ) {
        IconTile(it.icon, color = color, size = 32)
        Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
          Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Text(it.name, Modifier.weight(1f).alignByBaseline(), tone = Tone.Default, maxLines = 1)
            Text(money(it.total), Modifier.alignByBaseline(), weight = 500, tone = Tone.Default, tabular = true)
            Text("${pct(it.total, total)}%", Modifier.width(36.dp).alignByBaseline(), Variant.Caption, tabular = true, align = TextAlign.End)
          }
          Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(fill)) {
            Box(Modifier.fillMaxWidth(if (top == 0.0) 0f else (it.total / top).toFloat().coerceIn(0f, 1f)).fillMaxHeight().background(color, CircleShape))
          }
        }
      }
    }
  }
}

/** One month in [MonthSpendBars]. */
data class MonthValue(val label: String, val value: Double)

/**
 * Spending for the last few months as small bars: the current month in the accent, the rest neutral.
 * Tap a bar to read its amount; the current month's shows by default.
 */
@Composable
fun MonthSpendBars(months: List<MonthValue>) {
  val accent = theme.primary
  val neutral = theme.lineStrong
  val last = months.size - 1
  var pick by remember { mutableIntStateOf(last) }
  val max = (months.map { it.value } + 1.0).max()
  val barH = 64f
  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
      Text(months.getOrNull(pick)?.label ?: "", Modifier.alignByBaseline(), Variant.Caption)
      Text(money(months.getOrNull(pick)?.value ?: 0.0), Modifier.alignByBaseline(), weight = 600, tone = Tone.Default, tabular = true)
    }
    Row(Modifier.fillMaxWidth().height(barH.dp), Arrangement.spacedBy(8.dp), Alignment.Bottom) {
      months.forEachIndexed { i, m ->
        Box(Modifier.weight(1f).fillMaxHeight().pressable(0.96f, label = "${m.label}: ${money(m.value)}", selected = i == pick) { pick = i }, Alignment.BottomCenter) {
          Box(
            Modifier.fillMaxWidth().height(maxOf(3f, (m.value / max).toFloat() * barH).dp).alpha(if (i == pick || i == last) 1f else 0.75f)
              .background(if (i == last) accent else neutral, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)),
          )
        }
      }
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
      months.forEachIndexed { i, m ->
        Text(m.label.split(" ")[0], Modifier.weight(1f), Variant.Caption, align = TextAlign.Center, weight = if (i == pick) 600 else 400, tone = if (i == pick) Tone.Default else Tone.Muted)
      }
    }
  }
}

/** One month in [CashFlowBars]. */
data class MonthFlow(val label: String, val income: Double, val expense: Double)

/**
 * Money in and out for the last few months as paired bars: spending in the accent (what this app
 * watches), income as a quiet neutral beside it. Tap a month to read in, out and what was kept.
 */
@Composable
fun CashFlowBars(months: List<MonthFlow>, outLabel: String = "Spent") {
  val c = theme
  val accent = c.primary
  val neutral = c.lineStrong
  val last = months.size - 1
  var pick by remember { mutableIntStateOf(last) }
  val max = (months.flatMap { listOf(it.income, it.expense) } + 1.0).max()
  val barH = 112f
  // A full year (12 pairs) needs thinner bars to fit a phone's width.
  val many = months.size > 8
  val bar = if (many) 6.dp else 9.dp
  val gap = if (many) 4.dp else 8.dp
  val m = months.getOrNull(pick)
  val kept = if (m != null) m.income - m.expense else 0.0
  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
    if (m != null) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp, Alignment.Start)) {
      Text(m.label, Modifier.alignByBaseline(), Variant.Small, tone = Tone.Default, weight = 500)
      Box(Modifier.weight(1f).alignByBaseline(), Alignment.CenterEnd) {
        Text(
          buildAnnotatedString {
            append("In ${money(m.income)} · Out ${money(m.expense)} · ")
            withStyle(SpanStyle(fontWeight = FontWeight.W500, color = if (kept < 0) c.danger else c.fg)) { append(if (kept < 0) "Short ${money(-kept)}" else "Kept ${money(kept)}") }
          },
          variant = Variant.Small, tabular = true, maxLines = 1,
        )
      }
    }
    Row(Modifier.fillMaxWidth().height(barH.dp), Arrangement.spacedBy(gap), Alignment.Bottom) {
      months.forEachIndexed { i, mo ->
        Row(
          Modifier.weight(1f).fillMaxHeight().pressable(0.96f, label = "${mo.label}: in ${money(mo.income)}, out ${money(mo.expense)}", selected = i == pick) { pick = i }
            .alpha(if (i == pick) 1f else 0.6f),
          Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally), Alignment.Bottom,
        ) {
          val shape = RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)
          Box(Modifier.width(bar).height(maxOf(2f, (mo.income / max).toFloat() * barH).dp).background(neutral, shape))
          Box(Modifier.width(bar).height(maxOf(2f, (mo.expense / max).toFloat() * barH).dp).background(accent, shape))
        }
      }
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(gap)) {
      months.forEachIndexed { i, mo ->
        Text(
          if (many) mo.label.take(1) else mo.label.split(" ")[0], Modifier.weight(1f), Variant.Caption, align = TextAlign.Center,
          weight = if (i == pick) 600 else 400, tone = if (i == pick) Tone.Default else Tone.Muted, maxLines = 1,
        )
      }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
      Swatch(neutral, "Money in")
      Swatch(accent, outLabel)
    }
  }
}

@Composable
private fun Swatch(color: Color, label: String) {
  Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(10.dp).background(color, RoundedCornerShape(3.dp)))
    Text(label, variant = Variant.Caption, tone = Tone.Default)
  }
}

/** One category in [CategoryTrendList]: its last few months, oldest first. color: "#hex". */
data class CategoryTrend(val key: String, val name: String, val color: String, val icon: String, val months: List<Double>)

/**
 * Each category's last few months as a row: this month's amount, how it compares with its usual
 * (the three months before), and small bars in the category's colour with this month solid.
 * `upIsGood`: income, where going up is good (green), the opposite of spending.
 */
@Composable
fun CategoryTrendList(items: List<CategoryTrend>, upIsGood: Boolean = false) {
  val barH = 24f
  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp)) {
    for (it in items) {
      val color = hex(it.color)
      val now = it.months.lastOrNull() ?: 0.0
      val size = it.months.size
      val before = it.months.subList(maxOf(0, size - 4), maxOf(0, size - 1))
      val usual = if (before.isNotEmpty()) before.sum() / before.size else 0.0
      val change = if (usual > 0) (now - usual) / usual else null
      val max = (it.months + 1.0).max()
      val note = when {
        change == null -> if (now > 0) "New this month" else ""
        abs(change) < 0.1 -> "About usual"
        else -> "${if (change > 0) "+" else "−"}${(abs(change) * 100).roundToInt()}% vs usual"
      }
      Row(
        Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "${it.name}: ${money(now)} this month. $note. Usual ${money(usual)}." },
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
      ) {
        IconTile(it.icon, color = color, size = 32)
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
          Text(it.name, tone = Tone.Default, maxLines = 1)
          Text(
            note.ifEmpty { "Usually ${money(usual)}" }, variant = Variant.Caption, tabular = true,
            tone = if (change == null || abs(change) < 0.1) Tone.Muted else if ((change > 0) == !upIsGood) Tone.Danger else Tone.Success,
          )
        }
        Row(Modifier.height(barH.dp), Arrangement.spacedBy(3.dp), Alignment.Bottom) {
          it.months.forEachIndexed { i, v ->
            Box(
              Modifier.width(5.dp).height(maxOf(2f, (v / max).toFloat() * barH).dp).alpha(if (i == it.months.size - 1) 1f else 0.32f)
                .background(color, RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp)),
            )
          }
        }
        Text(money(now), Modifier.width(76.dp), weight = 500, tone = Tone.Default, tabular = true, align = TextAlign.End)
      }
    }
  }
}

/** One day in [SpendCalendar]. */
data class DayTotal(val total: Double, val count: Int)

private val WEEKDAYS = listOf("M", "T", "W", "T", "F", "S", "S")

/**
 * A month as a calendar, each day shaded by what was spent (one hue, light to dark; empty days stay
 * neutral). Tap a day to pick it. Days after `lastDay` (the rest of the running month) are faint.
 * `start`: the month's first day (epoch ms); `pick` and `lastDay` are 0-based day indexes.
 */
@Composable
fun SpendCalendar(start: Long, days: List<DayTotal>, lastDay: Int, pick: Int?, onPick: (Int?) -> Unit) {
  val c = theme
  val accent = c.primary
  val cal = Calendar.getInstance().apply { timeInMillis = start }
  val lead = (cal.get(Calendar.DAY_OF_WEEK) - 1 + 6) % 7 // Monday first
  val max = (days.map { it.total } + 1.0).max()
  val cells = MutableList<Int?>(lead) { null }.apply { addAll(days.indices) }
  while (cells.size % 7 != 0) cells += null
  val fmt = remember { SimpleDateFormat("EEEE, d MMMM", Locale.ENGLISH) }
  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
    Row(Modifier.fillMaxWidth()) {
      for (w in WEEKDAYS) Text(w, Modifier.weight(1f), Variant.Caption, align = TextAlign.Center)
    }
    Column(Modifier.fillMaxWidth()) {
      for (week in cells.chunked(7)) Row(Modifier.fillMaxWidth()) {
        for (i in week) {
          if (i == null) {
            Box(Modifier.weight(1f).aspectRatio(1f))
            continue
          }
          val d = days[i]
          val future = i > lastDay
          // Square root, so one big day doesn't wash every other day out.
          val level = if (d.total > 0) 0.18f + 0.82f * sqrt((d.total / max).toFloat()) else 0f
          val dark = level > 0.6f
          val label = fmt.format(Calendar.getInstance().apply { clear(); set(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), i + 1) }.time)
          val shape = RoundedCornerShape(8.dp)
          Box(Modifier.weight(1f).aspectRatio(1f).padding(2.dp)) {
            Box(
              Modifier.fillMaxSize().pressable(0.92f, enabled = !future, label = "$label: ${if (d.total > 0) money(d.total) else "nothing spent"}", selected = pick == i) { onPick(if (pick == i) null else i) }
                .alpha(if (future) 0.35f else 1f).clip(shape).background(if (level > 0f) lerp(c.fill, accent, level) else c.fill)
                .then(if (pick == i) Modifier.border(2.dp, c.fg, shape) else Modifier),
              Alignment.Center,
            ) {
              Text((i + 1).toString(), variant = Variant.Caption, weight = if (pick == i) 600 else 400, tabular = true, color = if (dark) c.onPrimary else c.fg)
            }
          }
        }
      }
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp, Alignment.End), Alignment.CenterVertically) {
      Text("Less", variant = Variant.Caption)
      for (l in listOf(0f, 0.35f, 0.65f, 1f)) {
        Box(Modifier.size(10.dp).background(if (l > 0f) lerp(c.fill, accent, 0.18f + 0.82f * l) else c.fill, RoundedCornerShape(3.dp)))
      }
      Text("More", variant = Variant.Caption)
    }
  }
}
