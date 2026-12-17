package com.pettagam.app.components

import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.DisposableEffect
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.StartOffsetType
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pettagam.app.theme.hex
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.GlowOrb
import com.pettagam.app.ui.IconTile
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import kotlin.math.cos
import kotlin.math.sin

private val TINTS = listOf("#1D6FE0", "#E4572E", "#12A150", "#7A5AF8", "#C98A0B", "#0E9AA7")

/** Things being gathered: small `flying` tiles drift into the orb one after another. Reduced motion: they rest around it. */
@Composable
private fun Gathering(icon: String, flying: String) {
  val still = reducedMotion()
  val t = rememberInfiniteTransition(label = "gather")
  val beat by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "beat")
  Box(Modifier.fillMaxWidth().height(230.dp), Alignment.Center) {
    for ((i, tint) in TINTS.withIndex()) {
      val k by t.animateFloat(
        0f, 1f, infiniteRepeatable(tween(3000, easing = LinearEasing), RepeatMode.Restart, StartOffset(i * 500, StartOffsetType.FastForward)), label = "tile$i",
      )
      // The golden angle: all round the circle, and never two in a row from the same side.
      val angle = i * 2.39996 + 0.5
      Box(Modifier.graphicsLayer {
        val p = if (still) 0.15f else k
        val far = 112.dp.toPx() * (1f - p * p) // slow to leave, quick at the end: drawn in
        translationX = (cos(angle) * far * 1.25).toFloat()
        translationY = (sin(angle) * far * 0.85).toFloat()
        val s = 1f - 0.55f * p
        scaleX = s; scaleY = s
        alpha = (if (p < 0.15f) p / 0.15f else if (p > 0.75f) (1f - p) / 0.25f else 1f).coerceIn(0f, 1f)
      }) { IconTile(flying, color = hex(tint), size = 36) }
    }
    Box(Modifier.graphicsLayer { val s = if (still) 1f else 1f + 0.05f * beat; scaleX = s; scaleY = s }) { GlowOrb(icon, theme.primary, 116) }
  }
}

/**
 * Work under way: what it is, how far (`fraction` null = can't be known, the bar just runs), and each step ticked
 * off. `flying`: what is being gathered (an envelope, a message), drawn drifting into the orb. `art` replaces that picture.
 */
@Composable
fun WorkProgress(icon: String, title: String, detail: String, fraction: Float?, steps: List<String>, at: Int, flying: String, art: @Composable () -> Unit = { Gathering(icon, flying) }) {
  val c = theme
  // A phone that sleeps after 15 seconds would stop the work half way.
  val view = LocalView.current
  DisposableEffect(view) {
    view.keepScreenOn = true
    onDispose { view.keepScreenOn = false }
  }
  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp)) {
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
      art()
      Text(title, variant = Variant.Heading)
      Text(detail, variant = Variant.Small, align = TextAlign.Center, tabular = true)
    }
    val bar = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape)
    if (fraction == null) LinearProgressIndicator(bar, color = c.primary, trackColor = c.fill)
    else {
      val shown by animateFloatAsState(fraction.coerceIn(0f, 1f), label = "progress")
      LinearProgressIndicator({ shown }, bar, color = c.primary, trackColor = c.fill, gapSize = 0.dp, drawStopIndicator = {})
    }
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
      steps.forEachIndexed { i, s ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
          Box(Modifier.size(24.dp), Alignment.Center) {
            if (i < at) Icon("check", 18, c.success, 2.6f)
            else if (i == at) CircularProgressIndicator(Modifier.size(18.dp), color = c.primary, strokeWidth = 2.dp)
            else Box(Modifier.size(8.dp).background(c.lineStrong, CircleShape))
          }
          Text(s, weight = if (i == at) 600 else 400, tone = if (i == at) Tone.Default else Tone.Muted)
        }
      }
    }
  }
}
