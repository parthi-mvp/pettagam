package com.pettagam.app.screens

import androidx.compose.runtime.Composable
import com.pettagam.app.components.AiSettings
import com.pettagam.app.nav.Params
import com.pettagam.app.ui.Screen

@Composable
fun AiAssistantScreen(p: Params) {
  Screen { AiSettings() }
}
