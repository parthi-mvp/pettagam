package com.pettagam.app.theme

import androidx.compose.ui.graphics.Color

/** "#rrggbb" or "#rrggbbaa" (CSS order) → Color. */
fun hex(s: String): Color {
  val v = s.removePrefix("#")
  return if (v.length == 8) Color((v.substring(6) + v.substring(0, 6)).toLong(16)) else Color(("ff$v").toLong(16))
}

/** The design tokens for the current mode and palette. Read with `theme.fgMuted`. */
class AppColors(private val t: Map<String, Color>, val dark: Boolean) {
  operator fun get(token: String): Color = t.getValue(token)
  val canvas = t.getValue("canvas")
  val surface = t.getValue("surface")
  val raised = t.getValue("raised")
  val sheet = t.getValue("sheet")
  val fill = t.getValue("fill")
  val line = t.getValue("line")
  val lineStrong = t.getValue("line-strong")
  val borderStrong = t.getValue("border-strong")
  val focus = t.getValue("focus")
  val fg = t.getValue("fg")
  val fgMuted = t.getValue("fg-muted")
  val fgSubtle = t.getValue("fg-subtle")
  val primary = t.getValue("primary")
  val primaryPressed = t.getValue("primary-pressed")
  val primaryMid = t.getValue("primary-mid")
  val primarySoft = t.getValue("primary-soft")
  val primaryFg = t.getValue("primary-fg")
  val onPrimary = t.getValue("on-primary")
  val brass = t.getValue("brass")
  val brassSoft = t.getValue("brass-soft")
  val brassFg = t.getValue("brass-fg")
  val brassDeep = t.getValue("brass-deep")
  val onBrass = t.getValue("on-brass")
  val hero = t.getValue("hero")
  val heroTop = t.getValue("hero-top")
  val heroTile = t.getValue("hero-tile")
  val onHero = t.getValue("on-hero")
  val onHeroMuted = t.getValue("on-hero-muted")
  val onHeroSoft = t.getValue("on-hero-soft")
  val heroPositive = t.getValue("hero-positive")
  val heroNegative = t.getValue("hero-negative")
  val success = t.getValue("success")
  val successSoft = t.getValue("success-soft")
  val successFg = t.getValue("success-fg")
  val danger = t.getValue("danger")
  val dangerSoft = t.getValue("danger-soft")
  val dangerFg = t.getValue("danger-fg")
  val warning = t.getValue("warning")
  val warningSoft = t.getValue("warning-soft")
  val warningFg = t.getValue("warning-fg")
  val scrim = t.getValue("scrim")
  val white = t.getValue("white")
  val black = t.getValue("black")
}
