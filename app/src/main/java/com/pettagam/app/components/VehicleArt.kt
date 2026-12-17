package com.pettagam.app.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.PathParser

// The vehicles of the garage, seen from the side, in the owner's colour. Our own drawings, 400 x 190, the road at y = 170.
// A line is a layer, back to front: "paint path", "paint:width path" for a stroke, or "wheel x y radius".

private const val HATCH = """
black M70 140 h260 v14 h-260 z
body M32 128 C30 112 34 104 46 99 C66 91 92 87 116 85 L154 56 C162 50 172 47 186 46 L272 46 C290 46 302 50 312 59 L340 86 C354 89 362 98 363 110 L365 134 C365 144 360 148 350 148 L48 148 C37 148 33 141 32 128 Z
shade M32 128 C120 134 270 134 365 126 L365 134 C365 144 360 148 350 148 L48 148 C37 148 33 141 32 128 Z
glass M130 85 L161 61 C167 56 175 54 186 54 L220 54 L220 85 Z
glass M227 54 L272 54 C286 54 296 57 304 64 L325 85 L227 85 Z
glint M146 85 L176 56 L188 54 L158 85 Z
shine:2 M52 101 C130 90 260 90 356 100
line:1.3 M222 88 L222 140 M128 90 C126 110 130 128 138 140 M292 90 C300 102 296 112 286 120
chrome:4 M196 102 h14 M262 102 h14
body M118 88 C112 80 116 76 124 77 L136 80 L136 89 Z
lamp M42 104 C52 98 66 96 78 96 L70 107 C60 110 48 111 39 112 Z
tail M346 92 C356 95 361 102 362 112 L350 110 C346 104 344 98 346 92 Z
black M33 122 L60 122 L56 134 L36 136 Z
arch 102 142 35
arch 300 142 35
wheel 102 142 28
wheel 300 142 28
"""

private const val SUV = """
black M110 138 h190 v14 h-190 z
body M30 122 C28 104 32 94 44 88 C64 80 92 77 116 75 L150 44 C157 38 166 35 180 34 L300 33 C314 33 324 36 332 44 L352 72 C362 76 368 84 369 98 L371 132 C371 142 366 147 356 147 L46 147 C35 147 31 138 30 122 Z
black M30 124 C60 128 340 128 370 122 L371 132 C371 142 366 147 356 147 L46 147 C35 147 31 138 30 124 Z
black:4 M176 31 L306 30
glass M128 75 L157 49 C163 44 170 42 180 42 L218 42 L218 76 Z
glass M226 42 L282 42 L282 76 L226 76 Z
glass M289 42 L298 42 C311 42 318 44 323 51 L338 74 L289 76 Z
glint M146 75 L178 43 L192 42 L160 75 Z
shine:2 M48 91 C130 80 270 80 362 92
line:1.3 M222 79 L222 138 M126 80 C122 100 126 122 134 136 M286 79 C292 96 288 108 280 116
chrome:4 M194 93 h16 M258 93 h16
body M116 78 C110 69 114 65 122 66 L136 69 L136 79 Z
lamp M36 98 C48 93 62 92 74 92 L66 101 C56 103 44 104 33 105 Z
lamp M40 112 h18 v9 h-19 z
tail M352 82 C362 84 367 90 368 102 L352 99 C350 93 350 87 352 82 Z
chrome M52 137 h40 v4 h-40 z
arch 104 140 38
arch 302 140 38
wheel 104 140 30
wheel 302 140 30
"""

private const val SEDAN = """
black M70 142 h260 v12 h-260 z
body M22 130 C20 116 24 109 36 104 C58 95 88 91 116 89 L158 62 C168 56 180 53 194 53 L244 53 C260 53 272 57 284 64 L322 88 C342 90 362 93 374 99 C380 103 381 110 381 118 L380 136 C379 145 374 149 364 149 L38 149 C27 149 23 142 22 130 Z
shade M22 130 C120 137 280 137 381 128 L380 136 C379 145 374 149 364 149 L38 149 C27 149 23 142 22 130 Z
glass M132 89 L166 67 C174 62 182 60 194 60 L214 60 L214 89 Z
glass M221 60 L244 60 C257 60 267 63 276 69 L304 88 L221 89 Z
glint M150 89 L184 61 L196 60 L164 89 Z
shine:2 M44 105 C130 93 280 93 374 103
line:1.3 M217 92 L217 142 M128 94 C126 114 130 130 138 142 M284 92 C294 104 290 114 280 122
chrome:4 M190 105 h14 M254 105 h14
chrome:1.6 M126 91 L310 90
body M118 91 C112 83 116 80 124 81 L136 84 L136 92 Z
lamp M32 109 C44 102 60 100 74 100 L64 110 C52 113 40 114 29 115 Z
tail M352 97 C366 98 376 101 379 107 L379 114 L356 111 Z
black M24 124 L52 125 L48 136 L27 136 Z
arch 98 143 34
arch 306 143 34
wheel 98 143 27
wheel 306 143 27
"""

private const val BIKE = """
black:9 M290 126 L214 130
wheel 108 128 42
wheel 296 128 42
chrome:6 M108 128 L142 58
black:8 M124 96 L143 56
black:6 M140 58 L166 46
black:5 M166 46 L180 50
black:5 M148 60 L150 30 L160 26
black:7 M214 132 L258 88 M214 132 L176 84 M176 84 L258 88
black:8 M296 128 L222 128
grey M172 96 L236 96 L246 128 C244 140 232 146 216 146 L188 146 C176 146 170 138 170 126 Z
chrome:3 M180 106 h50 M178 114 h56 M178 122 h58
chrome:9 M190 144 C214 154 250 152 330 136
black M196 78 C226 80 262 74 292 62 C306 58 318 58 322 62 C318 74 300 82 282 86 L236 92 C216 92 200 88 196 78 Z
body M146 70 C158 54 182 48 204 54 C216 58 222 68 226 80 C214 92 190 98 166 94 C154 92 146 84 146 70 Z
shine:3 M160 64 C174 56 192 56 206 62
body M244 92 L300 80 C292 98 272 106 250 106 Z
body M62 96 C76 80 112 76 140 92 L134 97 C112 86 88 88 70 100 Z
black M300 80 L338 86 L334 94 L300 90 Z
tail M316 64 L330 66 L326 76 L312 76 Z
lamp M126 54 C116 58 112 70 118 80 L136 76 L142 56 Z
"""

private const val SCOOTER = """
black:8 M262 132 L300 140
wheel 106 142 28
wheel 298 142 28
chrome:7 M106 142 L128 92
grey M232 126 L292 130 L298 148 L244 150 Z
chrome:8 M262 152 L330 146
shade M122 60 C112 80 112 106 124 124 L154 138 L232 140 L230 124 L170 122 C152 112 148 84 150 58 Z
body M120 56 C104 80 102 108 116 128 C128 138 144 142 158 142 L164 126 C146 114 142 86 148 54 Z
body M78 118 C86 100 116 98 138 116 L136 130 C118 114 98 114 84 126 Z
body M226 140 C218 116 222 96 238 86 L326 78 C340 84 344 98 338 108 C322 104 300 106 284 116 C272 124 266 134 264 142 Z
shine:3 M242 94 L322 86
shine:3 M122 66 C112 84 112 104 120 118
black M222 84 C220 72 232 68 250 70 C276 72 300 64 322 66 C332 68 334 78 326 82 L240 92 C230 92 224 90 222 84 Z
chrome:4 M318 72 L350 68 L352 78
tail M326 84 L342 88 L342 98 L330 96 Z
body M112 44 C122 34 146 34 154 46 L150 62 L114 62 Z
lamp M110 46 C104 50 104 58 110 62 L122 60 L124 46 Z
black:6 M146 44 L172 36
black:4 M140 40 L146 18 L156 14
"""

private class Layer(val paint: String, val width: Float, val path: Path?, val at: List<Float>)

private fun layersOf(art: String) = art.trim().lines().map { line ->
  val (head, rest) = line.split(" ", limit = 2)
  val paint = head.substringBefore(':')
  if (paint == "wheel" || paint == "arch") Layer(paint, 0f, null, rest.split(" ").map { it.toFloat() })
  else Layer(paint, head.substringAfter(':', "0").toFloat(), PathParser().parsePathString(rest).toPath(), emptyList())
}

/** kind → its drawing, read once. */
private val DRAWINGS by lazy { mapOf("car" to HATCH, "suv" to SUV, "sedan" to SEDAN, "bike" to BIKE, "scooter" to SCOOTER).mapValues { layersOf(it.value) } }

private val RUBBER = Color(0xFF1B1D20)
private val ALLOY = listOf(Color(0xFFE3E6EA), Color(0xFF8D949C))

private fun DrawScope.wheel(x: Float, y: Float, r: Float, spokes: Int) {
  val c = Offset(x, y)
  drawCircle(Brush.verticalGradient(listOf(Color(0xFF34373B), RUBBER), y - r, y + r), r, c)
  val rim = r * 0.68f
  drawCircle(Color(0xFF3B3F44), rim, c)
  for (i in 0 until spokes) rotate(i * 360f / spokes, c) { drawLine(Brush.verticalGradient(ALLOY, y - rim, y), c, Offset(x, y - rim), r * if (spokes > 5) 0.1f else 0.2f) }
  drawCircle(Brush.verticalGradient(ALLOY, y - rim, y + rim), rim, c, style = Stroke(r * 0.1f))
  drawCircle(ALLOY[0], r * 0.16f, c)
}

/** A vehicle from the side. `color`: its paint. */
@Composable
fun VehicleArt(kind: String, color: Color, modifier: Modifier = Modifier) {
  val layers = remember(kind) { DRAWINGS[kind] ?: DRAWINGS.getValue("car") }
  Canvas(modifier.aspectRatio(400f / 190f)) {
    val body = Brush.verticalGradient(0f to lerp(color, Color.White, 0.35f), 0.5f to color, 1f to lerp(color, Color.Black, 0.3f), startY = 34f, endY = 150f)
    val edge = if (color.luminance() < 0.05f) Color.White.copy(alpha = 0.28f) else Color.Black.copy(alpha = 0.22f)
    fun brush(p: String): Brush = when (p) {
      "body" -> body
      "shade" -> SolidColor(lerp(color, Color.Black, 0.42f))
      "glass" -> Brush.verticalGradient(listOf(Color(0xFF5A6570), Color(0xFF23292F)), 40f, 92f)
      "glint" -> SolidColor(Color.White.copy(alpha = 0.16f))
      "shine" -> SolidColor(Color.White.copy(alpha = 0.55f))
      "line" -> SolidColor(Color.Black.copy(alpha = 0.28f))
      "chrome" -> SolidColor(Color(0xFFB4BAC1))
      "grey" -> Brush.verticalGradient(listOf(Color(0xFF767D85), Color(0xFF3A3F45)), 90f, 150f)
      "lamp" -> Brush.verticalGradient(listOf(Color.White, Color(0xFFC9D3DC)), 50f, 122f)
      "tail" -> SolidColor(Color(0xFFC62828))
      else -> Brush.verticalGradient(listOf(Color(0xFF3A3D41), RUBBER), 30f, 150f)
    }
    withTransform({ scale(size.width / 400f, size.width / 400f, Offset.Zero) }) {
      // Its shadow on the road.
      withTransform({ scale(1f, 0.075f, Offset(200f, 170f)) }) {
        drawCircle(Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.38f), Color.Transparent), Offset(200f, 170f), 190f), 190f, Offset(200f, 170f))
      }
      for (l in layers) when {
        l.paint == "wheel" -> wheel(l.at[0], l.at[1], l.at[2], if (l.at[2] > 35f) 10 else 5)
        l.paint == "arch" -> drawCircle(Color(0xFF111315), l.at[2], Offset(l.at[0], l.at[1]))
        l.width > 0 -> drawPath(l.path!!, brush(l.paint), style = Stroke(l.width, cap = StrokeCap.Round, join = StrokeJoin.Round))
        else -> {
          drawPath(l.path!!, brush(l.paint))
          // Keeps a white car off a white page, and a black one off a black page.
          if (l.paint == "body" || l.paint == "lamp") drawPath(l.path, edge, style = Stroke(1.2f, join = StrokeJoin.Round))
        }
      }
    }
  }
}
