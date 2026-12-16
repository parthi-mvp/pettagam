package com.pettagam.app.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.pettagam.app.theme.EASE_OUT
import com.pettagam.app.theme.theme

/** What a figure is made of, side by side. Parts of nothing are left out; a sliver still shows. */
@Composable
fun SplitBar(parts: List<Pair<Double, Color>>, modifier: Modifier = Modifier) {
  val real = parts.filter { it.first > 0 }
  if (real.isEmpty()) return
  val all = real.sumOf { it.first }
  Row(modifier.fillMaxWidth().height(10.dp), Arrangement.spacedBy(3.dp)) {
    for ((v, ink) in real) Box(Modifier.weight((v / all).toFloat().coerceAtLeast(0.015f)).fillMaxHeight().background(ink, RoundedCornerShape(3.dp)))
  }
}

/** Runs from 0 to `value` the first time it's seen, then follows it. */
@Composable
private fun filling(value: Float): Float {
  var seen by rememberSaveable { mutableStateOf(false) }
  LaunchedEffect(Unit) { seen = true }
  val v by animateFloatAsState(if (seen || reducedMotion()) value else 0f, tween(700, easing = EASE_OUT), label = "gauge")
  return v
}

/** A ruler of ticks, lit up to `progress` (0..1). `mark`: a taller tick, where an even pace would be. */
@Composable
fun TickGauge(progress: Double, ink: Color, modifier: Modifier = Modifier, mark: Double? = null) {
  val c = theme
  val p = filling(progress.coerceIn(0.0, 1.0).toFloat())
  Canvas(modifier.fillMaxWidth().height(34.dp)) {
    val n = (size.width / 7.dp.toPx()).toInt().coerceAtLeast(10)
    val step = size.width / n
    val w = 3.dp.toPx()
    val at = mark?.let { (it.coerceIn(0.0, 1.0) * (n - 1)).toInt() }
    for (i in 0 until n) {
      val lit = p > 0f && (i + 0.5f) / n <= p.coerceAtLeast(0.5f / n)
      val x = step * (i + 0.5f)
      val h = if (i == at) size.height else size.height * 0.62f
      drawLine(if (i == at) c.fg else if (lit) ink else c.lineStrong.copy(alpha = 0.6f), Offset(x, (size.height - h) / 2), Offset(x, (size.height + h) / 2), w, StrokeCap.Round)
    }
  }
}

/** A ring filled to `progress`, around whatever sits in it. */
@Composable
fun RingGauge(progress: Double, ink: Color, size: Int, content: @Composable () -> Unit) {
  val c = theme
  val p = filling(progress.coerceIn(0.0, 1.0).toFloat())
  Box(Modifier.size(size.dp), Alignment.Center) {
    Canvas(Modifier.matchParentSize()) {
      val w = 4.dp.toPx()
      val box = Size(this.size.width - w, this.size.height - w)
      drawArc(c.fill, 0f, 360f, false, Offset(w / 2, w / 2), box, style = Stroke(w))
      if (p > 0f) drawArc(ink, -90f, 360f * p, false, Offset(w / 2, w / 2), box, style = Stroke(w, cap = StrokeCap.Round))
    }
    content()
  }
}
