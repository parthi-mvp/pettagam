package com.pettagam.app.screens

import com.pettagam.app.ui.GlowHero
import com.pettagam.app.theme.theme
import com.pettagam.app.theme.paletteById
import com.pettagam.app.theme.fontById
import com.pettagam.app.theme.ThemePreference
import androidx.compose.runtime.Composable
import com.pettagam.app.components.FontPicker
import com.pettagam.app.components.ModePicker
import com.pettagam.app.components.TextSizePicker
import com.pettagam.app.components.ThemePicker
import com.pettagam.app.lib.HapticsPreference
import com.pettagam.app.nav.Params
import com.pettagam.app.ui.FormSection
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.SwitchRow

@Composable
fun AppearanceScreen(p: Params) {
  val palette = paletteById(ThemePreference.palette)
  Screen {
    GlowHero(
      "ms:palette", theme.primary, palette.name,
      "${palette.description}\n${when (ThemePreference.preference) { "light" -> "Light"; "dark" -> "Dark"; else -> "Follows your phone" }} · ${fontById(ThemePreference.font).name}",
    )
    FormSection("Mode", card = true) { ModePicker() }
    FormSection("Colour theme", card = true) { ThemePicker() }
    FormSection("Font", card = true) { FontPicker() }
    FormSection("Text size", card = true) { TextSizePicker() }
    FormSection("Feel", card = true) {
      SwitchRow(
        "Haptic feedback", HapticsPreference.enabled, { HapticsPreference.set(it) },
        description = "A light tap when you save, sync or pick something",
      )
    }
  }
}
