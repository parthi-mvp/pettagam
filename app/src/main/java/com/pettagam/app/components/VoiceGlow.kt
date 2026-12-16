package com.pettagam.app.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import com.pettagam.app.theme.theme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/*
 * The living light behind talking: soft colour drifting along the bottom edge and waves that rise with the voice.
 * Plain gradients and paths (no blur or shaders), so it looks the same on every Android version. Everything that
 * moves is read while drawing, so a frame costs one redraw and no recomposition.
 */

/** Seconds that flow faster when there's more going on; frozen with "remove animations" on. */
@Composable
private fun flowTime(phase: String): () -> Float {
  val still = reducedMotion()
  val speed by rememberUpdatedState(when (phase) { "thinking" -> 2.4f; "speaking" -> 1.5f; "listening" -> 1.15f; "ready" -> 0.8f; else -> 0.5f })
  val calm by rememberUpdatedState(phase == "ready")
  val t = remember { mutableFloatStateOf(0f) }
  LaunchedEffect(still) {
    if (still) return@LaunchedEffect
    var last = withFrameMillis { it }
    var pace = speed
    while (true) withFrameMillis { now ->
      // Only breathing (the tab bar, an empty chat): every other frame is plenty and half the battery.
      if (calm && now - last < 28) return@withFrameMillis
      val dt = (now - last).coerceAtMost(64) / 1000f
      last = now
      pace += (speed - pace) * (dt * 4f).coerceAtMost(1f) // ease into the new pace
      t.floatValue += dt * pace
    }
  }
  return { t.floatValue }
}

@Composable
private fun colours(): List<Color> = theme.let { listOf(it.primary, it.brass, it.heroPositive, it.primaryMid) }

/** 0..1: how much energy to draw with. Speaking has no level of its own, so it gets a speech-like rhythm. */
private fun energy(phase: String, level: Float, t: Float) = when (phase) {
  "listening" -> 0.22f + level * 0.78f
  "speaking" -> 0.42f + 0.3f * sin(t * 5.2f) * sin(t * 2.3f + 1f)
  "ready" -> 0.3f + 0.16f * sin(t * 1.7f) // breathing: awake, but not listening
  "thinking" -> 0.3f + 0.08f * sin(t * 2f)
  else -> 0.14f
}

/** `level` is a function so a change of loudness redraws this alone, not the whole bar. Fills its space: light pooled at the bottom edge with waves crossing it. */
@Composable
fun VoiceGlow(phase: String, level: () -> Float, modifier: Modifier = Modifier) {
  val time = flowTime(phase)
  val lift = animateFloatAsState(level(), spring(dampingRatio = 0.7f, stiffness = 260f), label = "level")
  val think = animateFloatAsState(if (phase == "thinking") 1f else 0f, tween(450), label = "think")
  val colours = colours()
  val strength = if (theme.dark) 0.5f else 0.42f
  val ground = theme.canvas
  Canvas(modifier) {
    val t = time()
    val e = energy(phase, lift.value, t)
    // The chat above melts into the light instead of being cut off.
    val fade = 36.dp.toPx()
    drawRect(Brush.verticalGradient(listOf(ground.copy(alpha = 0f), ground), -fade, 0f), Offset(0f, -fade), Size(size.width, fade))
    pools(colours, t, e, strength, phase == "thinking")
    waves(colours, t, e, think.value)
  }
}

private fun DrawScope.pools(colours: List<Color>, t: Float, e: Float, strength: Float, sweeping: Boolean) {
  val w = size.width
  val h = size.height
  // The accent stays a small warm spark at one side: spread wide, it turns the greens and blues muddy.
  val lights = listOf(colours[3], colours[2], colours[0], colours[1])
  lights.forEachIndexed { i, c ->
    val accent = i == lights.lastIndex
    val strength = if (accent) strength * 0.8f else strength
    // Listening: each colour sways around its own place. Thinking: they chase each other across the edge.
    val x = if (sweeping) w * (0.5f + 0.5f * sin(t * 0.9f + i * PI.toFloat() / 2)) else w * ((i + 0.5f) / lights.size + 0.13f * sin(t * (0.5f + i * 0.13f) + i * 1.7f))
    val r = (if (accent) 0.6f else 1f) * h * (0.62f + 0.5f * e + 0.07f * sin(t * 0.8f + i * 2.1f))
    val centre = Offset(x, h * 1.04f)
    drawCircle(Brush.radialGradient(0f to c.copy(alpha = strength), 0.45f to c.copy(alpha = strength * 0.45f), 1f to Color.Transparent, center = centre, radius = r), r, centre)
  }
}

/** `think` 0..1 turns the voice-shaped waves into one packet of light sweeping from side to side. */
private fun DrawScope.waves(colours: List<Color>, t: Float, e: Float, think: Float) {
  val w = size.width
  val mid = size.height * 0.56f
  val top = size.height * 0.34f
  val step = (if (think > 0.02f) 3 else 8).dp.toPx() // the packet's ripples are tight: coarse steps show as corners
  val path = Path() // one, rewound for each wave
  for (i in 0 until 4) {
    path.rewind()
    val turns = 1.6f + i * 0.55f
    val amp = top * (e + 0.35f * think) * (1f - i * 0.17f)
    val at = 0.5f + 0.4f * sin(t * 0.95f - i * 0.22f) // the packet's place; each strand trails the one before
    var x = 0f
    while (x <= w + step) {
      val u = (x / w).coerceAtMost(1f)
      val speech = sin(u * PI.toFloat()).coerceAtLeast(0f).pow(1.8f) // still at both ends, alive in the middle
      val packet = exp(-(u - at) * (u - at) / 0.014f)
      val envelope = speech + (packet - speech) * think
      val y = mid + amp * envelope * sin(u * (turns + 3.5f * think) * 2f * PI.toFloat() + t * (2.1f + i * 0.5f) * (if (i % 2 == 0) 1 else -1) + i)
      if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
      x += step
    }
    val c = colours[i % colours.size]
    val brush = Brush.horizontalGradient(0f to Color.Transparent, 0.25f to c.copy(alpha = 0.75f), 0.75f to c.copy(alpha = 0.75f), 1f to Color.Transparent)
    drawPath(path, brush, alpha = 0.22f, style = Stroke(9.dp.toPx(), cap = StrokeCap.Round)) // halo
    drawPath(path, brush, style = Stroke((2.4f - i * 0.35f).dp.toPx(), cap = StrokeCap.Round))
  }
}

/** The orb under the finger: turning colour with a bright core, swelling with the voice. Draw the icon over it. */
@Composable
fun VoiceOrb(phase: String, level: () -> Float, modifier: Modifier = Modifier) {
  val time = flowTime(phase)
  val lift = animateFloatAsState(level(), spring(dampingRatio = 0.6f, stiffness = 320f), label = "orb")
  val awake = animateFloatAsState(if (phase == "idle") 0f else 1f, tween(260), label = "awake")
  val think = animateFloatAsState(if (phase == "thinking") 1f else 0f, tween(450), label = "rings")
  val (a, b, c, d) = colours()
  val deep = theme.hero
  Canvas(modifier) {
    val t = time()
    val e = energy(phase, lift.value, t)
    val r = size.minDimension / 2 * (0.62f + 0.12f * e * awake.value)
    for (k in 3 downTo 1) drawCircle(a.copy(alpha = 0.10f * awake.value), r * (1f + k * (0.07f + 0.09f * e)))
    if (think.value > 0.01f) for ((i, tint) in listOf(c, b).withIndex()) {
      // Two bright arcs chasing round the orb in opposite directions.
      val ring = r * (1.2f + i * 0.16f) * (0.85f + 0.15f * think.value)
      rotate(t * (if (i == 0) 95f else -70f)) {
        drawArc(
          Brush.sweepGradient(0f to Color.Transparent, 0.45f to tint.copy(alpha = 0.95f * think.value), 0.5f to Color.Transparent, center = center), 0f, 180f, false,
          Offset(center.x - ring, center.y - ring), Size(ring * 2, ring * 2), style = Stroke((3f - i * 0.8f).dp.toPx(), cap = StrokeCap.Butt),
        )
      }
    }
    rotate(t * 60f) { drawCircle(Brush.sweepGradient(listOf(a, b, c, d, a), center), r) }
    rotate(-t * 38f) { drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.5f), Color.Transparent), Offset(center.x + r * 0.42f, center.y - r * 0.4f), r * 0.9f), r) }
    // A deep centre, so the white icon reads on any theme.
    drawCircle(Brush.radialGradient(0f to deep.copy(alpha = 0.92f), 0.62f to deep.copy(alpha = 0.72f), 1f to Color.Transparent, center = center, radius = r * 0.98f), r)
  }
}

/** Behind the big orb on an empty chat: soft light circling it, and thin orbits with sparks travelling along them. */
@Composable
fun VoiceAura(modifier: Modifier = Modifier) {
  val time = flowTime("ready")
  val colours = colours()
  val line = theme.fgSubtle
  val strength = if (theme.dark) 0.42f else 0.34f
  Canvas(modifier) {
    val t = time()
    val half = size.minDimension / 2
    val lights = listOf(colours[3], colours[2], colours[0], colours[1])
    lights.forEachIndexed { i, c ->
      val a = t * (0.35f + i * 0.06f) + i * PI.toFloat() / 2
      val accent = i == lights.lastIndex
      val r = half * (if (accent) 0.55f else 0.8f) * (1f + 0.06f * sin(t * 0.9f + i))
      val at = Offset(center.x + half * 0.3f * cos(a), center.y + half * 0.3f * sin(a))
      val k = if (accent) strength * 0.75f else strength
      drawCircle(Brush.radialGradient(0f to c.copy(alpha = k), 0.5f to c.copy(alpha = k * 0.35f), 1f to Color.Transparent, center = at, radius = r), r, at)
    }
    for (i in 0 until 3) {
      val r = half * (0.62f + i * 0.17f)
      drawCircle(line.copy(alpha = 0.22f - i * 0.05f), r, style = Stroke(1.dp.toPx()))
      val a = t * (0.5f - i * 0.12f) * (if (i % 2 == 0) 1 else -1) + i * 2f
      val c = colours[i]
      // A short comet tail behind each spark.
      for (k in 7 downTo 0) {
        val b = a - k * 0.055f * (if (i % 2 == 0) 1 else -1)
        drawCircle(c.copy(alpha = 0.9f - k * 0.11f), (3.2f - k * 0.3f).dp.toPx(), Offset(center.x + r * cos(b), center.y + r * sin(b)))
      }
    }
  }
}

/** A thin orbit with one spark running round it: marks the small assistant orb as alive. */
@Composable
fun VoiceOrbit(modifier: Modifier = Modifier) {
  val time = flowTime("ready")
  val (a, b) = colours()
  Canvas(modifier) {
    val w = 1.6.dp.toPx()
    val r = size.minDimension / 2 - w
    drawCircle(a.copy(alpha = 0.22f), r, style = Stroke(1.dp.toPx()))
    rotate(time() * 75f) {
      drawArc(
        Brush.sweepGradient(0f to Color.Transparent, 0.38f to b, 0.385f to Color.Transparent, center = center), 0f, 138f, false,
        Offset(center.x - r, center.y - r), Size(r * 2, r * 2), style = Stroke(w),
      )
    }
  }
}
