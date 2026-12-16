package com.pettagam.app.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pettagam.app.App
import com.pettagam.app.components.BankLogo
import com.pettagam.app.components.Fact
import com.pettagam.app.db.getSetting
import com.pettagam.app.db.useLiveQuery
import com.pettagam.app.lib.dateLabel
import com.pettagam.app.lib.haptic
import com.pettagam.app.mail.MAIL_CURSOR
import com.pettagam.app.mail.connectGmail
import com.pettagam.app.mail.describeMailError
import com.pettagam.app.mail.disconnectGmail
import com.pettagam.app.mail.gmailAccount
import com.pettagam.app.mail.mailBanks
import com.pettagam.app.nav.Params
import com.pettagam.app.nav.router
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.DialogButton
import com.pettagam.app.ui.FormSection
import com.pettagam.app.ui.GlowHero
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.dialog
import com.pettagam.app.ui.toast
import kotlinx.coroutines.launch

/** More → Gmail: connect once, then bring in payments your banks emailed about. */
@Composable
fun GmailScreen(@Suppress("UNUSED_PARAMETER") p: Params) {
  var account by remember { mutableStateOf<String?>(null) }
  var last by remember { mutableStateOf<Long?>(null) }
  var loaded by remember { mutableStateOf(false) }
  var busy by remember { mutableStateOf(false) }
  val banks = useLiveQuery(listOf("accounts")) { mailBanks(it) }.data

  LaunchedEffect(Unit) {
    App.dbReady.await()
    account = gmailAccount(App.db)
    last = getSetting(App.db, MAIL_CURSOR)?.toLongOrNull()
    loaded = true
  }

  fun connect() {
    busy = true
    App.scope.launch {
      try {
        val email = connectGmail(App.db)
        if (email != null) {
          account = email
          haptic.success()
          toast.success("Gmail connected", email)
        }
      } catch (e: Exception) {
        haptic.error()
        dialog("Couldn’t connect Gmail", describeMailError(e))
      } finally {
        busy = false
      }
    }
  }

  fun disconnect() = dialog(
    "Disconnect Gmail?", "Pettagam stops reading your bank emails. Entries already added stay.\n\nTo take the permission back fully, also remove Pettagam in Google Account → Security → Third-party apps.",
    listOf(
      DialogButton("Cancel", "cancel"),
      DialogButton("Disconnect", "destructive") {
        App.scope.launch {
          disconnectGmail(App.db)
          account = null
        }
      },
    ),
  )

  Screen {
    if (!loaded) return@Screen
    val email = account
    if (email == null) GlowHero("ms:mail", theme.primary, "Connect Gmail", "Banks email you about small payments they may not send an SMS for.") {
      Button(if (busy) "Connecting…" else "Connect Gmail", ::connect, fullWidth = true, loading = busy, enabled = !busy)
      Text("Google may say it hasn’t verified this app. That’s expected for an app that isn’t on the Play Store: tap Advanced, then continue.", variant = Variant.Caption)
    } else GlowHero("ms:mark_email_read", theme.success, "Gmail connected", email + (last?.let { "\nLast email added: ${dateLabel(it)}" } ?: "")) {
      Button("Check for payments", { router.push("/sms-import", "from" to "gmail") }, fullWidth = true, icon = "search", enabled = !banks.isNullOrEmpty())
    }

    FormSection("Banks it looks for", card = true) {
      if (banks.isNullOrEmpty()) {
        Text("None yet. Set the bank on your accounts, so Pettagam knows whose emails to read.", variant = Variant.Small)
        Button("Open accounts", { router.push("/accounts") }, variant = ButtonVariant.Secondary, fullWidth = true)
      } else for (b in banks) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        BankLogo(bank = b, size = 32)
        Text(b.name, Modifier.weight(1f), weight = 500, maxLines = 1)
      }
    }

    FormSection("Your privacy", card = true) {
      Fact("ms:visibility", "#1D6FE0", "Read-only: Pettagam can’t send, change or delete your mail.")
      Fact("ms:filter_alt", "#12A150", "Google’s permission covers your whole inbox, but Pettagam only asks Gmail for emails from the banks above.")
      Fact("ms:mobile", "#7A5AF8", "Emails go straight from Gmail to this phone. They’re never sent to the AI or any server.")
      Fact("ms:fact_check", "#C98A0B", "You check every payment before it’s added. One you already have from an SMS is left out.")
    }

    if (email != null) Button("Disconnect Gmail", ::disconnect, variant = ButtonVariant.Secondary, fullWidth = true)
  }
}
