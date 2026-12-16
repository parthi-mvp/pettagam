package com.pettagam.app.screens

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
  Screen {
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
