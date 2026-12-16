package com.pettagam.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pettagam.app.theme.theme

/** A hairline that shifts from the brand colour to the accent: the same light as the AI orb. */
@Composable
fun glowEdge(strength: Float = 0.5f): Brush = Brush.linearGradient(listOf(theme.primary.copy(alpha = strength), theme.line, theme.brass.copy(alpha = strength)))

/** The AI chat's chips: slightly see-through, lit along the edge. */
fun Modifier.glass(radius: Dp = 22.dp, strength: Float = 0.4f) = composed {
  val shape = RoundedCornerShape(radius)
  clip(shape).background(theme.surface.copy(alpha = if (theme.dark) 0.72f else 0.86f)).border(1.dp, glowEdge(strength), shape)
}
