package com.pettagam.app.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring

/** Design system motion: 180–240ms ease-out; nothing celebratory on spending. */
val EASE_OUT = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)

object Duration {
  const val PRESS = 120
  const val RELEASE = 220
  const val ENTER = 220
  const val STAGGER = 40
  const val SHEET = 240
}

/** Small UI responding to a tap: one settle, no wobble. (damping 24, stiffness 320, mass 0.8) */
fun <T> springSnappy() = spring<T>(dampingRatio = 0.75f, stiffness = 400f)

/** Larger surfaces settling into place. (damping 26, stiffness 260, mass 0.9) */
fun <T> springSoft() = spring<T>(dampingRatio = 0.85f, stiffness = 289f)
