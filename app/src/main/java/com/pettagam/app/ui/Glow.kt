package com.pettagam.app.ui

import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import com.pettagam.app.components.Icon
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.pettagam.app.theme.theme

/** The big preview cards (a new category, a budget's target): corners a step rounder than tiles. */
val RadiusGlowHero = RoundedCornerShape(20.dp)

/**
 * A surface lit by `tint`: a pool of the colour from the top corner (`hero`: from the top middle, brighter), edged in
 * it on dark. The look of the category and budget screens, so things read by colour at a glance.
 */
fun Modifier.glow(tint: Color, hero: Boolean = false, shape: Shape = if (hero) RadiusGlowHero else RadiusCard): Modifier = composed {
  val c = theme
  val pool = tint.copy(alpha = if (hero) (if (c.dark) 0.38f else 0.22f) else (if (c.dark) 0.30f else 0.16f))
  val edge = if (hero) tint.copy(alpha = if (c.dark) 0.35f else 0.25f) else if (c.dark) tint.copy(alpha = 0.22f) else c.line
  clip(shape).background(c.surface)
    .drawBehind {
      val at = if (hero) Offset(size.width / 2, 0f) else Offset(size.width, 0f)
      drawRect(Brush.radialGradient(listOf(pool, Color.Transparent), at, size.width * if (hero) 0.7f else 0.95f))
    }
    .border(1.dp, edge, shape)
}

/**
 * An icon as a lit orb: a halo of `tint`, a thin ring fading round its edge with a dot riding on it, a disc lit from
 * the top left, the icon on it. The centrepiece of a preview card (a new category, a budget's target).
 */
@Composable
fun GlowOrb(icon: String, tint: Color, size: Int = 108) = GlowOrb(tint, size) { Icon(icon, (size * 0.26f).toInt(), it, 2f) }

/** The same orb with anything on it; `content` gets the ink that reads on the disc. */
@Composable
fun GlowOrb(tint: Color, size: Int, content: @Composable (Color) -> Unit) {
  val lit = lerp(tint, Color.White, 0.32f)
  // White on a deep colour; on a pale one (amber, the pastels of dark themes) white fades away, so a dark shade of it.
  val ink = if (tint.luminance() > 0.3f) lerp(tint, Color.Black, 0.8f) else Color.White
  Box(
    Modifier.size(size.dp).drawBehind {
      val r = this.size.minDimension / 2
      val ring = r * 0.88f
      drawCircle(Brush.radialGradient(listOf(tint.copy(alpha = 0.32f), Color.Transparent), center, r), r)
      drawCircle(
        Brush.sweepGradient(listOf(tint.copy(alpha = 0.05f), tint.copy(alpha = 0.9f), tint.copy(alpha = 0.05f)), center), ring,
        style = Stroke(1.5.dp.toPx()),
      )
      // The dot where the ring is brightest: the sweep's middle, on the left.
      drawCircle(tint, 3.dp.toPx(), Offset(center.x - ring, center.y))
      val disc = r * 0.62f
      drawCircle(Brush.radialGradient(listOf(lit, tint), Offset(center.x - disc * 0.4f, center.y - disc * 0.45f), disc * 1.5f), disc)
      // A rim of light on the disc's upper edge: glass, not paint.
      drawCircle(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.45f), Color.Transparent), center.y - disc, center.y), disc, style = Stroke(1.dp.toPx()))
    },
    Alignment.Center,
  ) { content(ink) }
}

/** The top card of a settings page: an orb, where things stand in two lines, and the one control that matters most. */
@Composable
fun GlowHero(icon: String, tint: Color, title: String, subtitle: String, content: (@Composable ColumnScope.() -> Unit)? = null) =
  Column(Modifier.fillMaxWidth().glow(tint, hero = true).padding(16.dp), Arrangement.spacedBy(14.dp)) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
      GlowOrb(icon, tint, 76)
      Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
        Text(title, variant = Variant.Heading, maxLines = 2)
        Text(subtitle, variant = Variant.Small, maxLines = 4)
      }
    }
    content?.invoke(this)
  }
