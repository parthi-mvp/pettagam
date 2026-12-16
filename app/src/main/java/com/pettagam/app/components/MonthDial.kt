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
import androidx.compose.ui.unit.dp
import com.pettagam.app.lib.haptic
import com.pettagam.app.theme.EASE_OUT
import com.pettagam.app.theme.theme
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The month as an instrument: one bar per day around the ring (longer = more spent; days to come are dots), and
 * inside it an arc for the budget used, with a notch where an even pace would be today.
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
          if (!anywhere && hypot(dx, dy) < size.width / 2f * 0.6f) return null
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
      val inner = r * 0.74f
      val room = r * 0.24f
      val width = 5.dp.toPx()
      for (i in 0 until days) {
        val a = ((i + 0.5f) / days * 2 * PI - PI / 2).toFloat()
        val dir = Offset(cos(a), sin(a))
        val from = center + dir * inner
        if (i > today) { drawCircle(c.lineStrong, 1.6.dp.toPx(), from); continue }
        // Square root, so one big day (rent) doesn't flatten all the others.
        val v = sqrt((daily.getOrElse(i) { 0.0 } / top).coerceIn(0.0, 1.0)).toFloat()
        val grow = EASE_OUT.transform((p.value * 1.7f - i.toFloat() / days * 0.7f).coerceIn(0f, 1f))
        val ink = when { i == pick -> c.fg; i == today -> c.brass; pick != null -> c.primary.copy(alpha = 0.4f); else -> c.primary }
        if (v == 0f) drawCircle(ink.copy(alpha = ink.alpha * 0.55f), 2.2.dp.toPx(), from)
        else drawLine(ink, from, center + dir * (inner + width + (room - width) * v * grow), width, StrokeCap.Round)
      }
      // Budget
      val ring = r * 0.63f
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
