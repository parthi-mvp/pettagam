package com.pettagam.app.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.pettagam.app.lib.haptic
import com.pettagam.app.theme.EASE_OUT
import com.pettagam.app.theme.FontFigures
import com.pettagam.app.theme.theme
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

private const val CELLS = 5

/** How many of a day's cells light up: none without spending, at least one with any. Square root, so one big day (rent) doesn't flatten the others. */
internal fun litCells(spent: Double, top: Double): Int =
  if (spent < 0.005 || top <= 0) 0 else ceil(sqrt(spent / top) * CELLS).toInt().coerceIn(1, CELLS) // below half a paisa is rounding left over from the running totals

/**
 * The month as an instrument: every day numbered round the rim, with a stack of cells under it that light up
 * outwards with what was spent (a dark stack = nothing spent). Inside, an arc for the budget used, with a notch
 * where an even pace would be today.
 * `daily` runs up to `today` (0-based). Tap a day, or hold and drag round the ring, to read it.
 */
@Composable
fun MonthDial(daily: List<Double>, days: Int, today: Int, used: Double?, state: String, pick: Int?, onPick: (Int?) -> Unit, label: String, modifier: Modifier = Modifier, centre: @Composable BoxScope.() -> Unit) {
  val c = theme
  var shown by rememberSaveable { mutableStateOf(false) }
  val still = reducedMotion()
  val p = remember { Animatable(if (shown || still) 1f else 0f) }
  LaunchedEffect(daily.isNotEmpty()) {
    if (daily.isEmpty()) return@LaunchedEffect
    p.animateTo(1f, tween(900, easing = LinearEasing))
    shown = true
  }
  val measurer = rememberTextMeasurer(days)
  val picked by rememberUpdatedState(pick)
  val choose by rememberUpdatedState(onPick)
  val last by rememberUpdatedState(today)
  val top = daily.maxOrNull()?.takeIf { it > 0 } ?: 1.0
  val arc = when (state) { "over" -> c.danger; "near" -> c.warning; else -> c.primary }

  Box(
    modifier.aspectRatio(1f).semantics { contentDescription = label }
      .pointerInput(days) {
        /** The day under the finger, or null off the ring or in days to come. */
        fun dayAt(o: Offset, anywhere: Boolean): Int? {
          val dx = o.x - size.width / 2f
          val dy = o.y - size.height / 2f
          if (!anywhere && hypot(dx, dy) < size.width / 2f * 0.5f) return null
          val turn = ((atan2(dy, dx) / (2 * PI) + 0.25 + 1.0) % 1.0)
          return (turn * days).toInt().coerceIn(0, days - 1).takeIf { it <= last }
        }
        detectTapGestures { o -> dayAt(o, false).let { d -> if (d != null) haptic.selection(); choose(if (d == picked) null else d) } }
      }
      .pointerInput(days) {
        detectDragGesturesAfterLongPress(onDragStart = { haptic.light() }) { change, _ ->
          val turn = ((atan2(change.position.y - size.height / 2f, change.position.x - size.width / 2f) / (2 * PI) + 0.25 + 1.0) % 1.0)
          val d = (turn * days).toInt().coerceIn(0, last)
          if (d != picked) { haptic.selection(); choose(d) }
          change.consume()
        }
      },
    Alignment.Center,
  ) {
    Canvas(Modifier.matchParentSize()) {
      val r = size.minDimension / 2
      val step = 360f / days
      val inner = r * 0.62f
      val pitch = r * 0.245f / CELLS
      val thick = pitch - 2.dp.toPx()
      for (i in 0 until days) {
        val a = ((i + 0.5f) / days * 2 * PI - PI / 2).toFloat()
        val lit = litCells(daily.getOrElse(i) { 0.0 }, top)
        val grow = EASE_OUT.transform((p.value * 1.7f - i.toFloat() / days * 0.7f).coerceIn(0f, 1f))
        val ink = if (i == today) c.brass else c.primary
        val fade = if (pick != null && pick != i) 0.35f else 1f
        for (k in 0 until CELLS) {
          val cr = inner + pitch * (k + 0.5f)
          val gap = Math.toDegrees((3.dp.toPx() / cr).toDouble()).toFloat()
          val on = k < lit * grow
          val ink2 = if (on) ink.copy(alpha = fade) else c.lineStrong.copy(alpha = if (i > today) 0.22f else 0.5f)
          drawArc(ink2, -90f + i * step + gap / 2, step - gap, false, Offset(center.x - cr, center.y - cr), Size(cr * 2, cr * 2), style = Stroke(thick))
        }
        // The day's number: solid where money was spent, in a disc when picked or today.
        val at = center + Offset(cos(a), sin(a)) * (r * 0.935f)
        val disc = when (i) { pick -> c.fg; today -> c.brass; else -> null }
        if (disc != null) drawCircle(disc, r * 0.062f, at)
        val text = measurer.measure(
          "${i + 1}",
          TextStyle(
            color = when { i == pick -> c.canvas; i == today -> c.onBrass; lit > 0 -> c.fg; i > today -> c.fgSubtle.copy(alpha = 0.6f); else -> c.fgSubtle },
            // Sized to the ring, not the font scale: 31 numbers have to fit round it.
            fontSize = (r * 0.072f).toSp(), fontFamily = FontFigures, fontWeight = if (lit > 0 || disc != null) FontWeight.W600 else FontWeight.W400,
          ),
        )
        drawText(text, topLeft = at - Offset(text.size.width / 2f, text.size.height / 2f))
      }
      // Budget
      val ring = r * 0.55f
      val box = Size(ring * 2, ring * 2)
      val at = Offset(center.x - ring, center.y - ring)
      drawCircle(c.fill, ring, style = Stroke(5.dp.toPx()))
      if (used != null) {
        drawArc(arc, -90f, 360f * used.coerceIn(0.0, 1.0).toFloat() * EASE_OUT.transform(p.value), false, at, box, style = Stroke(5.dp.toPx(), cap = StrokeCap.Round))
        val a = ((today + 1f) / days * 2 * PI - PI / 2).toFloat()
        val dir = Offset(cos(a), sin(a))
        drawLine(c.fgMuted, center + dir * (ring - 7.dp.toPx()), center + dir * (ring + 7.dp.toPx()), 2.dp.toPx(), StrokeCap.Round)
      }
    }
    centre()
  }
}
