package com.pettagam.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.pettagam.app.lib.haptic
import com.pettagam.app.theme.Duration
import com.pettagam.app.theme.EASE_OUT
import com.pettagam.app.theme.springSnappy
import com.pettagam.app.theme.theme

/**
 * The one pressable surface: sinks slightly while held, springs back. Put it FIRST in the chain (before clip /
 * background / padding) so the whole surface scales. scaleTo: 0.97 buttons and rows, 0.94 small icon buttons,
 * 1f for none. hapticKind: "selection" | "light" | …
 */
fun Modifier.pressable(
  scaleTo: Float = 0.97f, hapticKind: String? = null, enabled: Boolean = true, label: String? = null, role: Role? = Role.Button,
  selected: Boolean? = null, onPress: () -> Unit,
): Modifier = composed {
  val source = remember { MutableInteractionSource() }
  val p = remember { Animatable(0f) }
  LaunchedEffect(source) {
    source.interactions.collect {
      when (it) {
        is PressInteraction.Press -> p.animateTo(1f, tween(Duration.PRESS, easing = EASE_OUT))
        is PressInteraction.Release, is PressInteraction.Cancel -> p.animateTo(0f, springSnappy())
      }
    }
  }
  graphicsLayer { val s = 1f - p.value * (1f - scaleTo); scaleX = s; scaleY = s }
    .semantics {
      if (label != null) contentDescription = label
      if (selected != null) this.selected = selected
    }
    .clickable(source, indication = null, enabled = enabled, role = role) { haptic.fire(hapticKind); onPress() }
}

/** Box form of [pressable]. `modifier` carries the look (clip, background, padding). */
@Composable
fun PressableScale(
  onPress: () -> Unit, modifier: Modifier = Modifier, outer: Modifier = Modifier, scaleTo: Float = 0.97f, hapticKind: String? = null, enabled: Boolean = true,
  label: String? = null, selected: Boolean? = null, contentAlignment: Alignment = Alignment.Center, content: @Composable BoxScope.() -> Unit,
) = Box(outer.pressable(scaleTo, hapticKind, enabled, label, selected = selected, onPress = onPress).then(modifier), contentAlignment, content = content)

/** A plain tap: no scale, no ripple. */
fun Modifier.tap(label: String? = null, enabled: Boolean = true, onPress: () -> Unit) = pressable(1f, enabled = enabled, label = label, onPress = onPress)

private fun Modifier.shadow(shape: Shape, color: Color, radius: Dp, y: Dp) = dropShadow(shape, Shadow(radius = radius, color = color, offset = DpOffset(0.dp, y)))

private val INK = Color(0xFF14201E)

/** Tailwind-style shadows from global.css. Light mode only, as `dark:shadow-none`. Before clip / background. */
fun Modifier.shadowCard(shape: Shape) = composed { if (theme.dark) this else shadow(shape, INK.copy(alpha = 0.07f), 5.dp, 2.dp) }
fun Modifier.shadowRaised(shape: Shape) = composed { if (theme.dark) this else shadow(shape, INK.copy(alpha = 0.08f), 18.dp, 8.dp) }
fun Modifier.shadowFloat(shape: Shape) = composed { if (theme.dark) this else shadow(shape, INK.copy(alpha = 0.14f), 40.dp, 18.dp) }
fun Modifier.shadowPrimary(shape: Shape) = composed { if (theme.dark) this else shadow(shape, theme.primary.copy(alpha = 0.24f), 22.dp, 8.dp) }
