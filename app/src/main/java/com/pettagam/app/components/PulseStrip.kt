package com.pettagam.app.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pettagam.app.lib.haptic
import com.pettagam.app.theme.EASE_OUT
import com.pettagam.app.theme.theme
import kotlin.math.sqrt

/**
 * A month of money as a pulse: one column per day, in above the line, out below it. `today` (0-based) is null for a
 * past month. Tap a day, or slide along, to pick it; tap it again to let go.
 */
@Composable
fun PulseStrip(inflow: List<Double>, outflow: List<Double>, today: Int?, pick: Int?, onPick: (Int?) -> Unit, label: String, modifier: Modifier = Modifier) {
  val c = theme
  val days = inflow.size
  val picked by rememberUpdatedState(pick)
  val choose by rememberUpdatedState(onPick)
  val still = reducedMotion()
  val p = remember { Animatable(if (still) 1f else 0f) }
  LaunchedEffect(inflow, outflow) { if (p.value < 1f) p.animateTo(1f, tween(500, easing = EASE_OUT)) }
  // Square roots, so a salary or the rent doesn't flatten every other day.
  val topIn = sqrt((inflow.maxOrNull() ?: 0.0).coerceAtLeast(1.0))
  val topOut = sqrt((outflow.maxOrNull() ?: 0.0).coerceAtLeast(1.0))
  Canvas(
    modifier.fillMaxWidth().height(112.dp).semantics { contentDescription = label }
      .pointerInput(days) {
        detectTapGestures { o -> (o.x / size.width * days).toInt().coerceIn(0, days - 1).let { d -> haptic.selection(); choose(if (d == picked) null else d) } }
      }
      .pointerInput(days) {
        detectHorizontalDragGestures { change, _ ->
          val d = (change.position.x / size.width * days).toInt().coerceIn(0, days - 1)
          if (d != picked) { haptic.selection(); choose(d) }
          change.consume()
        }
      },
  ) {
    val slot = size.width / days
    val w = (slot * 0.56f).coerceAtMost(8.dp.toPx())
    val mid = size.height * 0.44f
    val gap = 3.dp.toPx()
    val round = CornerRadius(w / 2)
    for (i in 0 until days) {
      val x = slot * (i + 0.5f) - w / 2
      val fade = if (pick != null && pick != i) 0.28f else 1f
      if (pick == i) drawRoundRect(c.fill, Offset(slot * i, 0f), Size(slot, size.height), CornerRadius(6.dp.toPx()))
      val up = ((mid - gap) * sqrt(inflow[i]) / topIn * p.value).toFloat()
      val down = ((size.height - mid - gap) * sqrt(outflow[i]) / topOut * p.value).toFloat()
      if (up > 0f) up.coerceAtLeast(w).let { drawRoundRect(c.success.copy(alpha = fade), Offset(x, mid - gap - it), Size(w, it), round) }
      if (down > 0f) down.coerceAtLeast(w).let { drawRoundRect((if (i == today) c.brass else c.primary).copy(alpha = fade), Offset(x, mid + gap), Size(w, it), round) }
      if (up == 0f && down == 0f) drawCircle((if (i == today) c.brass else c.lineStrong).copy(alpha = fade), 1.6.dp.toPx(), Offset(x + w / 2, mid))
    }
  }
}
