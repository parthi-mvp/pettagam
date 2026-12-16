package com.pettagam.app.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.pettagam.app.components.Icon
import com.pettagam.app.nav.Params
import com.pettagam.app.sms.canDrawOverlays
import com.pettagam.app.sms.isSmsPopupEnabled
import com.pettagam.app.sms.isSmsReadingAvailable
import com.pettagam.app.sms.openAppSettings
import com.pettagam.app.sms.openOverlaySettings
import com.pettagam.app.sms.rememberSmsPopupPermissions
import com.pettagam.app.sms.setSmsPopupEnabled
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.Card
import com.pettagam.app.ui.CardVariant
import com.pettagam.app.ui.DialogButton
import com.pettagam.app.ui.FormSection
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.SwitchRow
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.dialog

@Composable
fun SmsAlertsScreen(p: Params) {
  var on by remember { mutableStateOf(isSmsPopupEnabled()) }
  var overlay by remember { mutableStateOf(canDrawOverlays()) }

  // Coming back from Android settings: pick up the permission the user just granted.
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { overlay = canDrawOverlays() }

  val askPermissions = rememberSmsPopupPermissions { ok ->
    if (!ok) {
      dialog(
        "SMS permission needed", "Allow “SMS” for Pettagam in system settings to get new bank alerts.",
        listOf(DialogButton("Not now", "cancel"), DialogButton("Open settings") { openAppSettings() }),
      )
    } else {
      setSmsPopupEnabled(true)
      on = true
    }
  }

  fun toggle(next: Boolean) {
    if (next) return askPermissions()
    setSmsPopupEnabled(false)
    on = false
  }

  if (!isSmsReadingAvailable) {
    Screen {
      Card { Text("Live bank SMS alerts work only on Android. iPhones don’t let apps read SMS.", variant = Variant.Muted) }
    }
    return
  }

  Screen {
    FormSection(title = "New bank SMS", card = true) {
      SwitchRow(
        "Pop up new bank SMS", on, { toggle(it) },
        description = "When a bank, card or UPI alert arrives, a card opens over the app you’re in with the amount, account and category filled in. Save in one tap.",
      )
    }

    if (on) {
      FormSection(title = "Show over other apps", card = true) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
          Icon(if (overlay) "check" else "bulb", 18, if (overlay) theme.success else theme.warningFg, 2.4f)
          Text(if (overlay) "Allowed" else "Not allowed yet", Modifier.weight(1f), weight = 500)
        }
        Text(
          if (overlay) "The card opens over whatever app you’re using. When the phone is locked you get a notification instead."
          else "Without “Display over other apps”, new alerts arrive as a notification; tap it to open the card.",
          variant = Variant.Small,
        )
        if (!overlay) Button("Allow display over other apps", { openOverlaySettings() }, fullWidth = true)
      }
    }

    if (on) {
      Card(variant = CardVariant.Brass, gap = 8.dp) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
          Icon("bulb", 16, theme.brassFg)
          Text("Oppo, OnePlus, Realme, Xiaomi, Vivo", weight = 600)
        }
        Text(
          "These phones stop closed apps from waking up. In Settings → Apps → Pettagam, turn on Auto-launch (or Allow background activity), " +
            "or new alerts may not pop up.",
          variant = Variant.Small, tone = Tone.Default,
        )
        Button("Open app settings", { openAppSettings() }, variant = ButtonVariant.Secondary, size = ButtonSize.Sm)
      }
    }

    Text(
      "Messages are read on this phone and only bank alerts open the card; OTPs, offers and chats are ignored. Nothing is saved until you tap " +
        "Save. Uses almost no battery: the app wakes only when an SMS arrives.",
      Modifier.padding(horizontal = 4.dp), variant = Variant.Caption,
    )
  }
}
