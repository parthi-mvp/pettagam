package com.pettagam.app.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.repeatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.pettagam.app.theme.EASE_OUT
import com.pettagam.app.theme.hex
import com.pettagam.app.theme.theme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * Illustrations for empty lists, one small scene per kind of list: a soft backdrop, the main
 * object, a few supporting pieces and brass sparkles. Each plays once as it appears (an empty
 * state is seen now and then, so ~0.8s of choreography is fine), then holds still: no idle loops,
 * nothing running while you read. Reduced motion: the finished scene.
 * Only transform and opacity animate (plus arc lengths), in the draw / layer phases.
 * kind: "accounts" | "transactions" | "budgets" | "goals" | "investments" | "tags" | "search" | "calendar" | "chart"
 */

private const val W = 240
private const val H = 176
private val IN_OUT = CubicBezierEasing(0.77f, 0f, 0.175f, 1f)
private val WHITE = Color.White

/** 0 → 1 after `delay` ms, eased out. With reduced motion it starts at 1. */
@Composable
private fun enter(delay: Int, duration: Int = 460): State<Float> {
  val reduced = reducedMotion()
  val p = remember { Animatable(if (reduced) 1f else 0f) }
  LaunchedEffect(Unit) { if (!reduced) p.animateTo(1f, tween(duration, delay, EASE_OUT)) }
  return p.asState()
}

private val BL = TransformOrigin(0f, 1f)
private val BOTTOM = TransformOrigin(0.5f, 1f)
private val BR = TransformOrigin(1f, 1f)
private val TOP = TransformOrigin(0.5f, 0f)

/** A positioned layer (left / top / size in the 240 × 176 stage) that rises / scales / turns into place as `p` goes 0 → 1. Draws in dp. */
@Composable
private fun Layer(
  p: State<Float>, left: Number, top: Number, w: Number, h: Number, x: Float = 0f, y: Float = 0f, scale: Float = 1f, rotate: Float = 0f,
  origin: TransformOrigin = TransformOrigin.Center, draw: DrawScope.() -> Unit,
) {
  Box(
    Modifier.offset(left.toFloat().dp, top.toFloat().dp).size(w.toFloat().dp, h.toFloat().dp).graphicsLayer {
      val v = p.value
      val k = 1 - v
      alpha = minOf(v * 1.6f, 1f)
      translationX = x.dp.toPx() * k
      translationY = y.dp.toPx() * k
      scaleX = 1 - (1 - scale) * k
      scaleY = scaleX
      rotationZ = rotate * k
      transformOrigin = origin
    },
  ) { Canvas(Modifier.fillMaxSize()) { scale(density, Offset.Zero) { draw() } } }
}

// ---- Drawing in dp, SVG style ----

private fun Color.a(a: Float) = if (a >= 1f) this else copy(alpha = alpha * a)
private fun DrawScope.circle(cx: Number, cy: Number, r: Number, color: Color, a: Float = 1f) = drawCircle(color.a(a), r.toFloat(), Offset(cx.toFloat(), cy.toFloat()))
private fun DrawScope.ring(cx: Number, cy: Number, r: Number, color: Color, width: Number, a: Float = 1f) =
  drawCircle(color.a(a), r.toFloat(), Offset(cx.toFloat(), cy.toFloat()), style = Stroke(width.toFloat()))
private fun DrawScope.rect(x: Number, y: Number, w: Number, h: Number, rx: Number, color: Color, a: Float = 1f) =
  drawRoundRect(color.a(a), Offset(x.toFloat(), y.toFloat()), Size(w.toFloat(), h.toFloat()), CornerRadius(rx.toFloat()))
private fun DrawScope.rectStroke(x: Number, y: Number, w: Number, h: Number, rx: Number, color: Color, width: Number) =
  drawRoundRect(color, Offset(x.toFloat() + 0f, y.toFloat()), Size(w.toFloat(), h.toFloat()), CornerRadius(rx.toFloat()), Stroke(width.toFloat()))
private fun DrawScope.ellipse(cx: Number, cy: Number, rx: Number, ry: Number, color: Color, a: Float = 1f) =
  drawOval(color.a(a), Offset(cx.toFloat() - rx.toFloat(), cy.toFloat() - ry.toFloat()), Size(rx.toFloat() * 2, ry.toFloat() * 2))
private fun DrawScope.fill(d: String, color: Color, a: Float = 1f) = drawPath(svgPath(d), color.a(a))
private fun DrawScope.stroke(d: String, color: Color, width: Number, a: Float = 1f, round: Boolean = false, roundJoin: Boolean = false) =
  drawPath(svgPath(d), color.a(a), style = Stroke(width.toFloat(), cap = if (round) StrokeCap.Round else StrokeCap.Butt, join = if (roundJoin) StrokeJoin.Round else StrokeJoin.Miter))
private fun DrawScope.line(x1: Number, y1: Number, x2: Number, y2: Number, color: Color, width: Number, a: Float = 1f, round: Boolean = false) =
  drawLine(color.a(a), Offset(x1.toFloat(), y1.toFloat()), Offset(x2.toFloat(), y2.toFloat()), width.toFloat(), if (round) StrokeCap.Round else StrokeCap.Butt)

/** SVG <text text-anchor="middle"> at a dp baseline point, drawn at full resolution. */
private fun DrawScope.glyph(m: TextMeasurer, text: String, x: Number, y: Number, size: Number, color: Color, weight: Int) =
  scale(1f / density, Offset.Zero) { svgText(m, text, x.toFloat(), y.toFloat(), size.toFloat(), density, color, weight, anchor = "middle") }

/** Four-point sparkle centred on (x, y). */
private fun sparkle(x: Int, y: Int, s: Int) = "M$x ${y - s}Q$x $y ${x + s} ${y}Q$x $y $x ${y + s}Q$x $y ${x - s} ${y}Q$x $y $x ${y - s}Z"

private class Ink(
  val primary: Color, val mid: Color, val soft: Color, val brass: Color, val brassSoft: Color, val brassFg: Color, val fill: Color, val line: Color,
  val surface: Color, val muted: Color, val canvas: Color, val m: TextMeasurer,
)

@Composable
private fun useInk(): Ink {
  val t = theme
  return Ink(t.primary, t.primaryMid, t.primarySoft, t.brass, t.brassSoft, t.brassFg, t.fill, t.line, t.surface, t.fgMuted, t.canvas, rememberTextMeasurer())
}

/** A coin with a rim and ₹, `r` its radius, at (ox, oy). Its box is (2r + 2) × (2r + 4). */
private fun DrawScope.coin(c: Ink, r: Float, ox: Float = 0f, oy: Float = 0f) = translate(ox, oy) {
  circle(r + 1, r + 3, r, c.brassFg)
  circle(r + 1, r + 1, r, c.brass)
  ring(r + 1, r + 1, r * 0.7f, WHITE, 1.4f, 0.45f)
  glyph(c.m, "₹", r + 1, r + 1 + r * 0.36f, r * 1.05f, WHITE.copy(alpha = 0.9f), 700)
}

/** The shared stage: a soft disc, a ground shadow, and sparkles that twinkle in last. */
@Composable
private fun Stage(c: Ink, sparkles: List<List<Int>> = listOf(listOf(34, 40, 7), listOf(204, 30, 5), listOf(214, 118, 6)), content: @Composable () -> Unit) {
  val disc = enter(0, 520)
  val glints = enter(620, 380)
  Box(Modifier.size(W.dp, H.dp).clearAndSetSemantics {}) {
    Layer(disc, 0, 0, W, H, scale = 0.86f) {
      circle(120, 86, 78, c.soft, 0.55f)
      circle(120, 86, 58, c.soft, 0.5f)
      ellipse(120, 160, 66, 6, c.line, 0.7f)
    }
    content()
    Layer(glints, 0, 0, W, H, scale = 0.4f) {
      sparkles.forEachIndexed { i, (x, y, s) -> fill(sparkle(x, y, s), if (i == 1) c.primary else c.brass, if (i == 1) 0.7f else 0.9f) }
      circle(52, 128, 3, c.brass, 0.5f)
      circle(190, 56, 2.5f, c.primary, 0.5f)
    }
  }
}

/* ---------- Accounts: three cards fan out of a stack, coins beside ---------- */

private const val CW = 116
private const val CH = 74

/** A card face turned `tilt` degrees about its centre. */
private fun DrawScope.card(tilt: Float, color: Color, extra: DrawScope.() -> Unit) = rotate(tilt, Offset(CW / 2f, CH / 2f)) {
  rect(0, 0, CW, CH, 12, color)
  extra()
}

@Composable
private fun AccountsArt() {
  val c = useInk()
  val cards = listOf(enter(80, 520), enter(170, 520), enter(260, 560))
  val coins = enter(520, 420)
  Stage(c) {
    Layer(cards[0], 50, 40, CW, CH, y = 18f, rotate = 12f, origin = BL) { card(-16f, c.brassSoft) { rect(12, 52, 40, 6, 3, c.brass, 0.5f) } }
    Layer(cards[1], 58, 46, CW, CH, y = 18f, rotate = 8f, origin = BL) { card(-5f, c.mid) { rect(12, 52, 46, 6, 3, WHITE, 0.35f) } }
    Layer(cards[2], 66, 60, CW, CH, y = 24f, rotate = -8f, origin = BL) {
      card(6f, c.primary) {
        rect(14, 18, 20, 15, 3.5f, c.brass)
        stroke("M14 25.5h20M24 18v15", c.brassFg, 1, 0.6f)
        stroke("M42 20a6 6 0 0 1 0 11M47 17a10 10 0 0 1 0 17", WHITE, 1.6f, 0.5f, round = true)
        for (g in 0..3) for (d in 0..3) circle(16 + g * 24 + d * 4.5f, 48, 1.5f, WHITE, if (g == 3) 0.85f else 0.45f)
        rect(14, 58, 36, 5, 2.5f, WHITE, 0.4f)
        circle(88, 60, 7, c.brass, 0.9f)
        circle(97, 60, 7, WHITE, 0.35f)
      }
    }
    Layer(coins, 170, 112, 26, 28, y = 10f) {
      coin(c, 12f, oy = 10f)
      coin(c, 12f, oy = 4f)
      coin(c, 12f)
    }
  }
}

/* ---------- Transactions: a receipt prints its lines; a coin and a tick join ---------- */

@Composable
private fun TransactionsArt() {
  val c = useInk()
  val paper = enter(60, 520)
  val rows = listOf(enter(240), enter(310), enter(380), enter(450))
  val total = enter(530)
  val coinP = enter(600, 420)
  val tick = enter(680, 380)
  val dots = listOf(c.brass, c.primary, hex("#C76B5B"), c.mid)
  val widths = listOf(34, 26, 38, 22)
  Stage(c) {
    Layer(paper, 72, 18, 96, 136, y = -16f) {
      val d = "M0 10a10 10 0 0 1 10-10h76a10 10 0 0 1 10 10v124l-8-5-8 5-8-5-8 5-8-5-8 5-8-5-8 5-8-5-8 5-8-5-8 5z"
      fill(d, c.surface)
      stroke(d, c.line, 1.5f)
      circle(48, 20, 9, c.soft)
      stroke("M44 20h8M48 16v8", c.primary, 2, round = true)
      rect(30, 34, 36, 4, 2, c.fill)
      line(12, 46, 84, 46, c.line, 1.2f)
      line(12, 104, 84, 104, c.line, 1.2f)
    }
    rows.forEachIndexed { i, p ->
      Layer(p, 84, 70 + i * 12, 72, 8, x = -8f) {
        circle(4, 4, 3.5f, dots[i])
        rect(12, 2, widths[i], 4, 2, c.fill)
        rect(58, 2, 14, 4, 2, c.line)
      }
    }
    Layer(total, 84, 128, 72, 8, x = -8f) {
      rect(0, 1, 24, 6, 3, c.muted, 0.5f)
      rect(46, 0, 26, 8, 4, c.primary)
    }
    Layer(coinP, 160, 26, 32, 34, y = -14f, scale = 0.7f) { coin(c, 15f) }
    Layer(tick, 54, 104, 30, 30, scale = 0.5f) {
      circle(15, 15, 14, c.primary)
      stroke("M9 15.5l4 4 8-9", WHITE, 2.4f, round = true, roundJoin = true)
    }
  }
}

/* ---------- Budgets: a donut draws its slices in turn; a legend fills in ---------- */

private class Slice(val start: Float, val frac: Float, val color: Color)

@Composable
private fun BudgetsArt() {
  val c = useInk()
  val base = enter(40, 420)
  val s = listOf(enter(160, 520), enter(420, 360), enter(600, 300))
  val legend = listOf(enter(500), enter(580), enter(660))
  val slices = listOf(Slice(0f, 0.42f, c.primary), Slice(0.43f, 0.2f, c.brass), Slice(0.64f, 0.12f, c.mid))
  Stage(c) {
    Layer(base, 44, 26, 120, 120, scale = 0.9f) {
      ring(60, 60, 44, c.fill, 18)
      // Each slice draws its arc from its start, clockwise from 12 o'clock.
      slices.forEachIndexed { i, x ->
        val sweep = 360f * x.frac * s[i].value
        if (sweep > 0f) drawArc(x.color, -90f + x.start * 360f, sweep, false, Offset(16f, 16f), Size(88f, 88f), style = Stroke(18f))
      }
      circle(60, 60, 28, c.surface)
      glyph(c.m, "₹", 60, 68, 22, c.muted, 600)
    }
    legend.forEachIndexed { i, p ->
      Layer(p, 168, 58 + i * 20, 44, 12, x = 10f) {
        rect(0, 1, 10, 10, 3, slices[i].color)
        rect(16, 3.5f, if (i == 0) 28 else if (i == 1) 20 else 14, 5, 2.5f, c.line)
      }
    }
  }
}

/* ---------- Goals: a coin drops into a jar of savings; a flag marks the target ---------- */

@Composable
private fun GoalsArt() {
  val c = useInk()
  val jar = enter(60, 500)
  val level = enter(300, 600)
  val coinP = enter(520, 520)
  val flag = enter(420, 520)
  Stage(c, listOf(listOf(40, 44, 7), listOf(196, 24, 5), listOf(206, 128, 6))) {
    Layer(jar, 78, 32, 84, 122, y = 10f) {
      // The savings inside: a rounded, clipped block that grows up from the jar's floor.
      scale(1f, 0.2f + 0.8f * level.value, Offset(42f, 114f)) {
        clipPath(Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(8f, 60f, 76f, 114f, CornerRadius(12f))) }) {
          translate(8f, 60f) {
            rect(0, 0, 68, 54, 0, c.soft)
            for ((x, y) in listOf(18 to 42, 40 to 44, 30 to 32, 52 to 34, 14 to 22)) {
              ellipse(x, y + 2, 10, 4.5f, c.brassFg)
              ellipse(x, y, 10, 4.5f, c.brass)
            }
          }
        }
      }
      rectStroke(2, 14, 80, 106, 18, c.primary, 2.5f)
      rect(12, 2, 60, 16, 5, c.primary)
      rect(20, 7, 44, 3, 1.5f, WHITE, 0.3f)
      rect(14, 36, 56, 20, 6, c.brassSoft)
      rect(22, 43.5f, 26, 5, 2.5f, c.brass)
      stroke("M14 70v28", WHITE, 3, 0.25f, round = true)
    }
    Layer(coinP, 106, 6, 30, 32, y = -40f) { coin(c, 14f) }
    Layer(flag, 172, 58, 40, 100, scale = 0.6f, origin = BL) {
      rect(2, 0, 3, 98, 1.5f, c.muted)
      fill("M5 4h28l-7 9 7 9H5z", c.brass)
      ellipse(4, 97, 10, 3, c.line)
    }
  }
}

/* ---------- Investments: a plant grows from a pot; bars rise behind it ---------- */

@Composable
private fun InvestmentsArt() {
  val c = useInk()
  val bars = listOf(enter(60), enter(130), enter(200))
  val pot = enter(120, 480)
  val stem = enter(320, 520)
  val leaves = listOf(enter(560, 460), enter(640, 460), enter(720, 460))
  val coinP = enter(700, 420)
  val heights = listOf(44, 70, 96)
  Stage(c) {
    bars.forEachIndexed { i, p ->
      Layer(p, if (i < 2) 40 + i * 26 else 178, H - 18 - heights[i], 20, heights[i], scale = 0.15f, origin = BOTTOM) {
        rect(0, 0, 20, heights[i], 6, if (i == 2) c.mid else c.soft)
      }
    }
    Layer(stem, 104, 36, 32, 84, scale = 0.05f, origin = BOTTOM) { stroke("M16 84C16 60 14 40 18 8", c.primary, 4, round = true) }
    Layer(leaves[0], 82, 74, 38, 30, scale = 0.3f, rotate = -40f, origin = BR) {
      fill("M38 28C24 30 4 24 0 6C16 0 34 8 38 28Z", c.mid)
      stroke("M38 28C26 20 14 14 6 9", WHITE, 1.4f, 0.5f)
    }
    Layer(leaves[1], 122, 54, 40, 32, scale = 0.3f, rotate = 40f, origin = BL) {
      fill("M0 30C14 32 36 26 40 6C24 0 4 8 0 30Z", c.primary)
      stroke("M0 30C12 22 24 16 34 10", WHITE, 1.4f, 0.5f)
    }
    Layer(leaves[2], 108, 20, 28, 24, scale = 0.3f, origin = BOTTOM) { fill("M14 24C2 20 0 8 6 0C18 2 26 12 14 24Z", c.brass) }
    Layer(pot, 84, 112, 72, 50, y = 12f) {
      ellipse(36, 8, 30, 6, c.brassFg)
      fill("M4 6h64l-8 42a4 4 0 0 1-4 2H16a4 4 0 0 1-4-2z", c.brass)
      rect(2, 2, 68, 10, 4, c.brass)
      rect(2, 2, 68, 10, 4, WHITE, 0.18f)
    }
    Layer(coinP, 158, 32, 26, 28, y = -10f, scale = 0.7f) { coin(c, 12f) }
  }
}

/* ---------- Tags: two tags swing in on their strings and come to rest ---------- */

/** A tag on its string, hung from the top centre, swinging from `from` degrees to rest after `delay`. `tilt` is its resting angle. */
@Composable
private fun Swing(from: Float, delayMs: Int, left: Int, top: Int, w: Int, h: Int, tilt: Float, draw: DrawScope.() -> Unit) {
  val reduced = reducedMotion()
  val r = remember { Animatable(if (reduced) 0f else from) }
  val show = enter(delayMs, 260)
  LaunchedEffect(Unit) {
    if (!reduced) {
      delay(delayMs.toLong())
      // Reanimated's { duration: 1000, dampingRatio: 0.42 }: a loose swing that settles in about a second.
      r.animateTo(0f, spring(dampingRatio = 0.42f, stiffness = 100f))
    }
  }
  Box(
    Modifier.offset(left.dp, top.dp).size(w.dp, h.dp).graphicsLayer {
      alpha = show.value
      rotationZ = r.value
      transformOrigin = TOP
    },
  ) { Canvas(Modifier.fillMaxSize()) { scale(density, Offset.Zero) { rotate(tilt, Offset(w / 2f, 0f)) { draw() } } } }
}

private fun DrawScope.tag(c: Ink, color: Color, ink: Color, w: Int, h: Int) {
  val s = 34
  line(w / 2f, 0, w / 2f, s + 10, c.muted, 1.5f)
  fill("M${w / 2f} ${s}L${w - 2} ${s + 22}V${s + h - 8}A6 6 0 0 1 ${w - 8} ${s + h - 2}H8A6 6 0 0 1 2 ${s + h - 8}V${s + 22}Z", color)
  circle(w / 2f, s + 16, 5, c.canvas)
  ring(w / 2f, s + 16, 5, ink, 1.5f)
  rect(12, s + 36, w - 24, 6, 3, ink, 0.85f)
  rect(12, s + 50, (w - 24) * 0.6f, 6, 3, ink, 0.45f)
}

@Composable
private fun TagsArt() {
  val c = useInk()
  val pin = enter(0, 300)
  Stage(c, listOf(listOf(38, 60, 7), listOf(204, 40, 5), listOf(200, 126, 6))) {
    Layer(pin, 110, 8, 20, 20, scale = 0.6f) {
      circle(10, 10, 8, c.primary)
      circle(8, 8, 2.5f, WHITE, 0.5f)
    }
    Swing(-28f, 120, 92, 16, 56, 78 + 34, 24f) { tag(c, c.soft, c.primary, 56, 78) }
    Swing(22f, 260, 120 - 34, 16, 68, 96 + 34, -10f) { tag(c, c.brassSoft, c.brass, 68, 96) }
  }
}

/* ---------- Search: a magnifier passes over a page and finds nothing ---------- */

@Composable
private fun SearchArt() {
  val c = useInk()
  val page = enter(40, 480)
  val reduced = reducedMotion()
  val x = remember { Animatable(0f) }
  val y = remember { Animatable(0f) }
  LaunchedEffect(Unit) {
    if (reduced) return@LaunchedEffect
    delay(300)
    launch { for ((v, ms) in listOf(-46f to 520, 20f to 560, 0f to 420)) x.animateTo(v, tween(ms, easing = IN_OUT)) }
    for ((v, ms) in listOf(-14f to 520, 18f to 560, 0f to 420)) y.animateTo(v, tween(ms, easing = IN_OUT))
  }
  val show = enter(200, 300)
  Stage(c) {
    Layer(page, 62, 22, 104, 128, y = 12f) {
      rect(0, 0, 104, 128, 14, c.surface)
      rectStroke(0, 0, 104, 128, 14, c.line, 1.5f)
      for (i in 0..4) {
        circle(18, 24 + i * 21, 5, if (i == 1) c.brassSoft else c.fill)
        rect(30, 21 + i * 21, if (i % 2 == 1) 40 else 58, 6, 3, c.fill)
      }
    }
    Box(
      Modifier.offset(116.dp, 58.dp).size(80.dp, 90.dp).graphicsLayer {
        alpha = show.value
        translationX = x.value.dp.toPx()
        translationY = y.value.dp.toPx()
      },
    ) {
      Canvas(Modifier.fillMaxSize()) {
        scale(density, Offset.Zero) {
          line(50, 52, 72, 80, c.brassFg, 11, round = true)
          line(50, 52, 70, 78, c.brass, 9, round = true)
          circle(32, 32, 27, c.canvas, 0.55f)
          ring(32, 32, 27, c.primary, 6)
          stroke("M18 26a15 15 0 0 1 12-10", WHITE, 3, 0.5f, round = true)
        }
      }
    }
  }
}

/* ---------- Calendar: a page settles, a day is marked with a pulse, a bell rings once ---------- */

@Composable
private fun CalendarArt() {
  val c = useInk()
  val page = enter(40, 500)
  val mark = enter(420, 320)
  val reduced = reducedMotion()
  val ring = remember { Animatable(0f) }
  val bellR = remember { Animatable(0f) }
  val bell = enter(300, 360)
  LaunchedEffect(Unit) {
    if (reduced) return@LaunchedEffect
    launch {
      delay(680)
      ring.animateTo(1f, repeatable(2, tween(1000, easing = EASE_OUT), RepeatMode.Restart))
    }
    delay(560)
    for (v in listOf(16f, -14f, 10f, -6f, 3f, 0f)) bellR.animateTo(v, tween(110, easing = IN_OUT))
  }
  fun cell(col: Int, row: Int) = Offset(12f + col * 17, 44f + row * 17)
  val marked = cell(4, 1)
  val px = 52
  val py = 26
  Stage(c, listOf(listOf(30, 50, 6), listOf(212, 24, 5), listOf(32, 132, 5))) {
    Layer(page, px, py, 134, 128, y = 12f) {
      rect(0, 8, 134, 118, 16, c.surface)
      rectStroke(0, 8, 134, 118, 16, c.line, 1.5f)
      fill("M0 24a16 16 0 0 1 16-16h102a16 16 0 0 1 16 16v8H0z", c.primary)
      rect(30, 0, 7, 18, 3.5f, c.muted)
      rect(97, 0, 7, 18, 3.5f, c.muted)
      rect(46, 17, 42, 6, 3, WHITE, 0.5f)
      for (row in 0 until 4) for (col in 0 until 7) {
        val p = cell(col, row)
        rect(p.x, p.y, 11, 10, 3, if (col > 4) c.soft else c.fill)
      }
    }
    // The pulse: a brass outline that grows and fades from the marked day, twice.
    Box(
      Modifier.offset((px + marked.x - 5).dp, (py + marked.y - 5).dp).size(21.dp, 20.dp).graphicsLayer {
        val v = ring.value
        alpha = if (v == 0f) 0f else 0.6f * (1 - v)
        scaleX = 1 + v * 1.1f
        scaleY = scaleX
      },
    ) { Canvas(Modifier.fillMaxSize()) { scale(density, Offset.Zero) { rectStroke(1, 1, 19, 18, 7, c.brass, 2) } } }
    Layer(mark, px + marked.x - 5, py + marked.y - 5, 21, 20, scale = 0.5f) { rect(0, 0, 21, 20, 7, c.brass) }
    Box(
      Modifier.offset(166.dp, 10.dp).size(48.dp, 52.dp).graphicsLayer {
        alpha = bell.value
        rotationZ = bellR.value
        transformOrigin = TransformOrigin(0.5f, 4f / 52f)
      },
    ) {
      Canvas(Modifier.fillMaxSize()) {
        scale(density, Offset.Zero) {
          circle(24, 5, 3.5f, c.brassFg)
          fill("M24 7c-10 0-15 8-15 17v9l-4 6h38l-4-6v-9c0-9-5-17-15-17z", c.brass)
          stroke("M15 24c0-6 3-10 7-11", WHITE, 2.4f, 0.45f, round = true)
          circle(24, 44, 5, c.brassFg)
        }
      }
    }
  }
}

/* ---------- Chart: a report card's bars rise in turn; this month in brass ---------- */

@Composable
private fun ChartArt() {
  val c = useInk()
  val card = enter(40, 480)
  val bars = listOf(enter(220), enter(270), enter(320), enter(370), enter(420), enter(470))
  val coinP = enter(640, 420)
  val heights = listOf(34, 52, 28, 62, 44, 72)
  val cx = 44
  val cy = 30
  Stage(c) {
    Layer(card, cx, cy, 152, 120, y = 12f) {
      rect(0, 0, 152, 120, 16, c.surface)
      rectStroke(0, 0, 152, 120, 16, c.line, 1.5f)
      rect(14, 14, 40, 6, 3, c.muted, 0.5f)
      rect(14, 26, 64, 9, 4.5f, c.fill)
      for (i in 0..2) line(14, 52 + i * 18, 138, 52 + i * 18, c.line, 1, 0.8f)
      line(14, 106, 138, 106, c.line, 1.5f)
    }
    bars.forEachIndexed { i, p ->
      Layer(p, cx + 20 + i * 20, cy + 106 - heights[i], 12, heights[i], scale = 0.1f, origin = BOTTOM) {
        rect(0, 0, 12, heights[i], 4, if (i == 5) c.brass else if (i == 3) c.mid else c.soft)
      }
    }
    Layer(coinP, 178, 14, 30, 32, y = -12f, scale = 0.7f) { coin(c, 14f) }
  }
}

/** The illustration for an empty list. kind: "accounts" | "transactions" | "budgets" | "goals" | "investments" | "tags" | "search" | "calendar" | "chart". */
@Composable
fun EmptyArt(kind: String) = when (kind) {
  "accounts" -> AccountsArt()
  "transactions" -> TransactionsArt()
  "budgets" -> BudgetsArt()
  "goals" -> GoalsArt()
  "investments" -> InvestmentsArt()
  "tags" -> TagsArt()
  "search" -> SearchArt()
  "calendar" -> CalendarArt()
  else -> ChartArt()
}
