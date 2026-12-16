package com.pettagam.app.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import com.pettagam.app.App
import com.pettagam.app.nav.Params
import com.pettagam.app.security.LOCK_AFTER
import com.pettagam.app.security.authenticate
import com.pettagam.app.security.biometricSupport
import com.pettagam.app.security.useAppLock
import com.pettagam.app.ui.Chips
import com.pettagam.app.ui.Choice
import com.pettagam.app.ui.FormSection
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.SwitchRow
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.dialog
import kotlinx.coroutines.launch

@Composable
fun SecurityScreen(p: Params) {
  val lock = useAppLock
  var method by remember { mutableStateOf("fingerprint or face") }
  var available by remember { mutableStateOf(true) }

  LaunchedEffect(Unit) {
    try {
      val s = biometricSupport()
      method = s.name
      available = s.available
    } catch (_: Exception) {
      available = false
    }
  }

  fun toggle(on: Boolean) {
    App.scope.launch {
      if (!on) {
        // Turning the lock off needs the owner too, or anyone holding the phone could switch it off.
        if (authenticate("Turn off app lock").success) lock.setEnabled(false)
        return@launch
      }
      val s = biometricSupport()
      available = s.available // may have been set up since the screen opened
      if (!s.available) {
        dialog(
          if (s.hardware) "Set up a fingerprint or face first" else "No fingerprint or face sensor",
          if (s.hardware) "Add a fingerprint or face (and a screen lock) in your phone settings, then turn this on."
          else "This phone can still use its PIN, pattern or password. Set a screen lock in phone settings.",
        )
        return@launch
      }
      if (authenticate("Turn on app lock").success) lock.setEnabled(true)
    }
  }

  Screen {
    FormSection(card = true) {
      SwitchRow(
        "Lock with $method", lock.enabled, ::toggle,
        description = "Pettagam asks for it when you open the app. Your phone PIN works as a backup.",
      )
    }

    if (lock.enabled) {
      FormSection("Lock after", card = true) {
        Chips(LOCK_AFTER.map { Choice(it.value.toString(), it.label) }, lock.lockAfter.toString(), { lock.setLockAfter(it.toInt()) })
        Text("How long Pettagam can be in the background before it asks again. Opening the camera to scan a bill doesn’t count.", variant = Variant.Small)
      }
    }

    if (!available) {
      Text("No fingerprint or face is set up on this phone. Add one in phone settings to use app lock.", variant = Variant.Small, tone = Tone.Danger)
    }

    Text(
      "This setting is for this phone only. While Pettagam is in the background, its screen is hidden from the recent-apps view.",
      Modifier.fillMaxWidth(), Variant.Caption, align = TextAlign.Center,
    )
  }
}
