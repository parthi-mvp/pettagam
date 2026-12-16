package com.pettagam.app.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.pettagam.app.theme.hex

private val SVG_PATHS = HashMap<String, Path>()

/** SVG path data → Path, parsed once. */
internal fun svgPath(d: String): Path = SVG_PATHS.getOrPut(d) { PathParser().parsePathString(d).toPath() }

/**
 * SVG <text>: (x, y) is the baseline point in viewBox units, `u` px per unit. anchor "start" | "middle".
 * Drawn unscaled so glyphs are crisp.
 */
internal fun DrawScope.svgText(
  m: TextMeasurer, text: String, x: Float, y: Float, fontSize: Float, u: Float, color: Color, weight: Int = 400, italic: Boolean = false,
  anchor: String = "start", letterSpacing: Float = 0f,
) {
  val layout = m.measure(
    text,
    TextStyle(color = color, fontSize = (fontSize * u).toSp(), fontWeight = FontWeight(weight), fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal, letterSpacing = (letterSpacing * u).toSp()),
    softWrap = false,
  )
  val left = x * u - if (anchor == "middle") layout.size.width / 2f else 0f
  drawText(layout, topLeft = Offset(left, y * u - layout.firstBaseline))
}

/**
 * A card network's mark, drawn as simple vectors (not the official artwork) so it stays crisp at any
 * size. `tone = "onCard"` is for the dark card faces (light wordmarks); `"surface"` for app backgrounds.
 * Width follows the mark's own proportions; give the height. network: "visa" | "mastercard" | "rupay" | …
 */
@Composable
fun NetworkMark(network: String, height: Int = 22, tone: String = "onCard", modifier: Modifier = Modifier) {
  val ink = if (tone == "onCard") Color.White else hex("#1a1f71")
  val m = rememberTextMeasurer()
  val ratio = when (network) {
    "visa" -> 2.6f
    "mastercard", "maestro", "amex", "unionpay" -> 1.6f
    "rupay" -> 3f
    "diners" -> 1.2f
    "discover" -> 3.4f
    else -> return
  }
  Canvas(modifier.size((height * ratio).dp, height.dp)) {
    val u = size.height / 20f
    fun shapes(block: DrawScope.() -> Unit) = scale(u, pivot = Offset.Zero) { block() }
    when (network) {
      "visa" -> svgText(m, "VISA", 26f, 16.5f, 18f, u, ink, 900, true, "middle", -0.5f)
      "mastercard", "maestro" -> shapes {
        val mc = network == "mastercard"
        drawCircle(hex(if (mc) "#eb001b" else "#e7001a"), 9f, Offset(11f, 10f))
        drawCircle(hex(if (mc) "#f79e1b" else "#00a2e5"), 9f, Offset(21f, 10f))
        // The overlap, in the blend the real mark shows.
        drawPath(svgPath("M16 2.6a9 9 0 0 1 0 14.8a9 9 0 0 1 0-14.8z"), hex(if (mc) "#ff5f00" else "#7375cf"))
      }
      "rupay" -> {
        svgText(m, "RuPay", 0f, 15.5f, 16f, u, ink, 900, true)
        shapes {
          drawPath(svgPath("M50 3l6 7-6 7z"), hex("#f47920"))
          drawPath(svgPath("M45 3l6 7-6 7z"), hex("#1b8e3f"))
        }
      }
      "amex" -> {
        shapes { drawRoundRect(hex("#2671b9"), Offset.Zero, Size(32f, 20f), CornerRadius(3f)) }
        svgText(m, "AMEX", 16f, 13.5f, 8.5f, u, Color.White, 900, anchor = "middle", letterSpacing = 0.3f)
      }
      "diners" -> shapes {
        val c = if (tone == "onCard") Color.White else hex("#0079be")
        drawCircle(c, 9f, Offset(12f, 10f), style = Stroke(2f))
        drawPath(svgPath("M9 4.8v10.4M15 4.8v10.4"), c, style = Stroke(2f))
      }
      "discover" -> {
        svgText(m, "DISC", 0f, 14.5f, 13f, u, ink, 800, letterSpacing = 0.5f)
        shapes { drawCircle(hex("#f58220"), 5.5f, Offset(41f, 10f)) }
        svgText(m, "VER", 47.5f, 14.5f, 13f, u, ink, 800, letterSpacing = 0.5f)
      }
      "unionpay" -> {
        shapes {
          drawPath(svgPath("M4 1h9l-4 18H0z"), hex("#e21836"))
          drawPath(svgPath("M13 1h9l-4 18H9z"), hex("#00447c"))
          drawPath(svgPath("M22 1h10l-4 18h-10z"), hex("#007b84"))
        }
        svgText(m, "UP", 17f, 13f, 6.5f, u, Color.White, 900, anchor = "middle")
      }
    }
  }
}
