package com.pettagam.app.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Variant

/** The system's "remove animations" setting (Settings → Accessibility), like useReducedMotion(). */
@Composable
internal fun reducedMotion(): Boolean {
  val ctx = LocalContext.current
  return android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
}

private val EASE_IN_OUT = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)

/**
 * "AI is thinking": a bulb, the label, three dots bouncing in turn and, with `chips`, placeholder chips
 * shimmering where the answers will land. Reduced motion: the same row, still.
 * Keyframe loops on opacity and a 3px lift only: no layout work per frame.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiThinking(label: String = "AI is thinking", chips: Int = 0) {
  val reduced = reducedMotion()
  val brass = theme.brassFg
  val soft = theme.primarySoft
  val t = rememberInfiniteTransition(label = "thinking")
  FlowRow(
    Modifier.semantics { contentDescription = label; progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate },
    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically,
  ) {
    Icon("bulb", 13, brass, 2.4f)
    Text(label, variant = Variant.Caption, weight = 500, color = brass)
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
      for (i in 0..2) {
        // 0% rest · 40% up and solid · 80% rest, held to 100%.
        val k by t.animateFloat(
          0f, 0f,
          infiniteRepeatable(keyframes { durationMillis = 900; 0f at 0 using EASE_IN_OUT; 1f at 360 using EASE_IN_OUT; 0f at 720 }, RepeatMode.Restart, StartOffset(i * 150)),
          label = "dot$i",
        )
        Box(Modifier.graphicsLayer { alpha = if (reduced) 0.6f else 0.35f + 0.65f * k; translationY = if (reduced) 0f else -3.dp.toPx() * k }.size(4.dp).background(brass, CircleShape))
      }
    }
    for (i in 0 until chips) {
      val k by t.animateFloat(
        0f, 0f,
        infiniteRepeatable(keyframes { durationMillis = 1100; 0f at 0 using EASE_IN_OUT; 1f at 550 using EASE_IN_OUT; 0f at 1100 }, RepeatMode.Restart, StartOffset(i * 180)),
        label = "chip$i",
      )
      Box(Modifier.graphicsLayer { alpha = if (reduced) 0.6f else 0.35f + 0.45f * k }.size((64 + i * 18).dp, 28.dp).background(soft, RoundedCornerShape(10.dp)))
    }
  }
}
