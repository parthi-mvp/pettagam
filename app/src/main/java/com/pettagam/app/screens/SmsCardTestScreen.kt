package com.pettagam.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.pettagam.app.db.listAccounts
import com.pettagam.app.db.useLiveQuery
import com.pettagam.app.lib.haptic
import com.pettagam.app.nav.Params
import com.pettagam.app.sms.canDrawOverlays
import com.pettagam.app.sms.openOverlaySettings
import com.pettagam.app.sms.rememberSmsPopupPermissions
import com.pettagam.app.sms.testSmsPopup
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.Choice
import com.pettagam.app.ui.Chips
import com.pettagam.app.ui.Field
import com.pettagam.app.ui.FormSection
import com.pettagam.app.ui.RadiusInput
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.Size
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val SAMPLES = listOf(Choice("upi", "UPI debit"), Choice("card", "Card spend"), Choice("salary", "Salary credit"), Choice("atm", "ATM cash"))
private val DELAYS = listOf(Choice("0", "Now"), Choice("5", "5 s"), Choice("10", "10 s"), Choice("30", "30 s"))

/** Bank-style alerts the parser reads, using your own account digits so the account matches. kind: upi | card | salary | atm */
private fun sampleSms(kind: String, acct: String, card: String): String {
  val day = SimpleDateFormat("dd-MM-yyyy", Locale.ENGLISH).format(Date())
  return when (kind) {
    "upi" -> "Rs.249.00 debited from A/c XX$acct on $day to VPA swiggy@icici. UPI Ref 431298765412. Not you? Call 18002586161 - HDFC Bank"
    "card" -> "Rs.1,840.00 spent on your Credit Card XX$card at AMAZON on $day. Avl limit Rs.84,160.00. Not you? Call 18002662 - ICICI Bank"
    "salary" -> "Your A/c XX$acct is credited with INR 65,000.00 on $day by NEFT from ACME TECHNOLOGIES PVT LTD (SALARY). Avl Bal INR 1,12,450.00 - SBI"
    else -> "Rs.2,000.00 withdrawn at ATM from A/c XX$acct on $day at MG ROAD CHENNAI. Avl Bal Rs.45,210.00 - Axis Bank"
  }
}

/** Developer tools → New-SMS card (dev builds only): fire the new-SMS card and notification without a real SMS. */
@Composable
fun SmsCardTestScreen(p: Params) {
  val accounts = useLiveQuery(listOf("accounts")) { db -> listAccounts(db) }.data
  val acct = accounts?.find { !it.last4.isNullOrEmpty() }?.last4 ?: "1234"
  val card = accounts?.find { it.type == "credit_card" && !it.last4.isNullOrEmpty() }?.last4 ?: acct

  var kind by rememberSaveable { mutableStateOf("upi") }
  var body by rememberSaveable { mutableStateOf("") }
  var delayS by rememberSaveable { mutableStateOf("10") }
  var left by remember { mutableIntStateOf(0) }
  var overlay by remember { mutableStateOf(canDrawOverlays()) }
  var notificationOnly by remember { mutableStateOf(false) }

  val text = body.ifEmpty { sampleSms(kind, acct, card) }

  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { overlay = canDrawOverlays() }

  // Countdown shown while a test is pending.
  LaunchedEffect(left) {
    if (left <= 0) return@LaunchedEffect
    delay(1000)
    left -= 1
  }

  // Notifications on Android 13+; READ_SMS for the inbox check. Fires whatever the answer.
  val askPermissions = rememberSmsPopupPermissions {
    haptic.light()
    testSmsPopup("AD-HDFCBK", text, delayS.toLong() * 1000, notificationOnly)
    left = delayS.toInt()
  }

  fun fire(only: Boolean) {
    notificationOnly = only
    askPermissions()
  }

  Screen {
    FormSection(title = "Test the new-SMS card", card = true) {
      Chips(SAMPLES, if (body.isNotEmpty()) null else kind, { kind = it; body = "" }, label = "Sample message")
      Field("Message (edit to try your own)", text, { body = it }, multiline = true)
      Chips(DELAYS, delayS, { delayS = it }, label = "Show after")

      if (left > 0) {
        Column(Modifier.fillMaxWidth().background(theme.brassSoft, RadiusInput).padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
          Text("${left}s", weight = 600, tone = Tone.Brass, tabular = true, size = Size.Xl2)
          Text("Switch to another app now", variant = Variant.Small, tone = Tone.Default)
        }
      }

      Button("Show card", { fire(false) }, icon = "sms", enabled = left <= 0, fullWidth = true)
      Button("Show notification only", { fire(true) }, variant = ButtonVariant.Secondary, enabled = left <= 0, fullWidth = true)

      if (!overlay) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("“Display over other apps” is off, so “Show card” falls back to a notification.", variant = Variant.Small, tone = Tone.Warning)
          Button("Allow display over other apps", { openOverlaySettings() }, variant = ButtonVariant.Tinted, size = ButtonSize.Sm)
        }
      }

      Text(
        "Uses your real account digits (••$acct) so the account matches. Saving from the card adds a real transaction; delete it from Activity " +
          "afterwards. Works even with the pop-up switch off. A locked phone always gets the notification.",
        variant = Variant.Caption,
      )
    }
  }
}
