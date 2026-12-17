package com.pettagam.app.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.pettagam.app.theme.theme
import kotlin.math.exp

/** How long each line's payee and amount are drawn, as a share of the sheet. */
private val ROWS = listOf(0.42f to 0.20f, 0.30f to 0.14f, 0.48f to 0.24f, 0.36f to 0.16f, 0.26f to 0.22f, 0.44f to 0.12f, 0.34f to 0.20f)

/** A statement under a scanner: a beam of light runs over the sheet and its lines light up as it passes. Reduced motion: the beam rests half way. */
@Composable
fun StatementScan() {
  val c = theme
  val still = reducedMotion()
  val t = rememberInfiniteTransition(label = "scan")
  val run by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2200), RepeatMode.Reverse), label = "beam")
  Box(Modifier.fillMaxWidth().height(260.dp), Alignment.Center) {
    VoiceAura(Modifier.size(260.dp))
    Canvas(Modifier.size(148.dp, 176.dp)) {
      val pad = 14.dp.toPx()
      val sheet = Size(size.width - pad * 2, size.height - pad * 2)
      val round = CornerRadius(12.dp.toPx())
      val beam = pad + sheet.height * (0.04f + 0.92f * if (still) 0.5f else run)
      drawRoundRect(c.surface, Offset(pad, pad), sheet, round)
      drawRoundRect(c.primary.copy(alpha = 0.35f), Offset(pad, pad), sheet, round, style = Stroke(1.dp.toPx()))

      val inset = pad + 12.dp.toPx()
      val wide = size.width - inset * 2
      val gap = sheet.height / (ROWS.size + 1)
      ROWS.forEachIndexed { i, (name, amount) ->
        val y = pad + gap * (i + 1)
        val d = (y - beam) / gap
        val lit = exp(-d * d)
        val w = (4f + 1.5f * lit).dp.toPx()
        fun bar(from: Float, to: Float, on: Color) = drawLine(lerp(c.lineStrong, on, lit), Offset(inset + wide * from, y), Offset(inset + wide * to, y), w, StrokeCap.Round)
        bar(0f, 0.06f, c.brass)
        bar(0.18f, 0.18f + name, c.primary)
        bar(1f - amount, 1f, c.brass)
      }

      // The beam: light pooled round a bright line that reaches past the sheet.
      val glow = 26.dp.toPx()
      drawRoundRect(Brush.verticalGradient(listOf(Color.Transparent, c.primary.copy(alpha = 0.28f), Color.Transparent), beam - glow, beam + glow), Offset(pad, pad), sheet, round)
      drawLine(Brush.horizontalGradient(0f to Color.Transparent, 0.2f to c.primary, 0.5f to c.brass, 0.8f to c.primary, 1f to Color.Transparent), Offset(0f, beam), Offset(size.width, beam), 2.5.dp.toPx())

      // The scanner's corners.
      val arm = 16.dp.toPx()
      for (x in listOf(0f, size.width)) for (y in listOf(0f, size.height)) {
        val sx = if (x == 0f) arm else -arm
        val sy = if (y == 0f) arm else -arm
        drawLine(c.primary, Offset(x, y), Offset(x + sx, y), 2.5.dp.toPx(), StrokeCap.Round)
        drawLine(c.primary, Offset(x, y), Offset(x, y + sy), 2.5.dp.toPx(), StrokeCap.Round)
      }
    }
  }
}
