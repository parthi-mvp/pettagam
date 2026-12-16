package com.pettagam.app.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import android.content.ClipData
import android.content.ClipboardManager
import com.pettagam.app.App
import com.pettagam.app.lib.dateLabel
import com.pettagam.app.lib.haptic
import com.pettagam.app.lib.money
import com.pettagam.app.mail.ScannedMail
import com.pettagam.app.sms.parseSms
import com.pettagam.app.sms.redactSms
import com.pettagam.app.theme.hex
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.Chips
import com.pettagam.app.ui.Choice
import com.pettagam.app.ui.Divider
import com.pettagam.app.ui.FormSection
import com.pettagam.app.ui.ListRow
import com.pettagam.app.ui.RadiusInput
import com.pettagam.app.ui.Sheet
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.rememberSheetRef
import com.pettagam.app.ui.toast

/** What became of an email, in the order worth looking at. */
private enum class Found(val label: String, val icon: String, val color: String, val about: String) {
  Unread("Couldn’t read", "ms:help", "#E4572E", "They mention a payment, in wording Pettagam doesn’t know yet. Add them yourself if they’re missing."),
  Have("Already have", "check", "#12A150", "The payment is in Pettagam already, from an SMS, another email, or added by you."),
  New("New", "plus", "#1D6FE0", "These are in the list to review."),
  Deleted("Deleted before", "ms:restore", "#C98A0B", "You added these once and deleted them. They’re marked in the review list: tick one to add it back."),
  Other("Not a payment", "ms:mail", "#8A94A6", "Updates, reminders and offers. Nothing to add."),
}

/** Everything a Gmail scan read and what it made of it, so nothing is left out without you being able to see why. */
@Composable
fun ScannedMails(mails: List<ScannedMail>, fresh: Set<String>, deleted: Set<String>) {
  val sheet = rememberSheetRef()
  val groups = remember(mails, fresh, deleted) {
    mails.groupBy { m ->
      val p = m.alert?.let(::parseSms)
      if (m.unread) Found.Unread else if (p == null) Found.Other else if (p.hash in fresh) Found.New else if (p.hash in deleted) Found.Deleted else Found.Have
    }
  }
  var shown by remember(groups) { mutableStateOf(Found.entries.first { it in groups }) }
  var open by remember { mutableStateOf<String?>(null) }

  FormSection("${mails.size} email${if (mails.size == 1) "" else "s"} scanned", card = true) {
    Column {
      Found.entries.filter { it in groups }.forEachIndexed { i, f ->
        if (i > 0) Divider()
        ListRow("${groups.getValue(f).size} ${f.label.lowercase()}", icon = f.icon, iconColor = hex(f.color), onPress = { shown = f; open = null; sheet.present() })
      }
    }
  }

  Sheet(sheet, "What was scanned", scrollable = true, height = 0.85f) {
    Chips(Found.entries.filter { it in groups }.map { Choice(it.name, "${it.label} ${groups.getValue(it).size}") }, shown.name, { shown = Found.valueOf(it); open = null })
    Text(shown.about, variant = Variant.Small)
    Column(Modifier.fillMaxWidth()) {
      groups[shown].orEmpty().forEachIndexed { i, m ->
        key(m.id) {
          if (i > 0) Divider()
          val p = remember(m) { m.alert?.let(::parseSms) }
          ListRow(
            p?.merchant ?: m.subject, subtitle = listOfNotNull(dateLabel(m.date), if (p?.merchant != null) m.subject else null).joinToString(" · "),
            icon = shown.icon, iconColor = hex(shown.color),
            right = p?.let { "${if (it.type == "income") "+" else "−"}${money(it.amount, true)}" }, rightColor = if (p?.type == "income") theme.success else null,
            onPress = { haptic.selection(); open = if (open == m.id) null else m.id },
          )
          if (open == m.id) Column(Modifier.fillMaxWidth().padding(bottom = 12.dp), Arrangement.spacedBy(8.dp)) {
            Box(Modifier.fillMaxWidth().background(theme.fill, RadiusInput).padding(12.dp)) { Text(m.text.ifEmpty { "Nothing readable in it." }, variant = Variant.Small, tone = Tone.Default) }
            if (shown == Found.Unread && m.text.isNotEmpty()) Button(
              "Copy with numbers hidden", {
                // Long enough to see the wording; account digits, UPI IDs, references and "Dear <name>" are masked.
                App.ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Bank email", redactSms("${m.subject}\n${m.text}").take(900)))
                haptic.success()
                toast.success("Copied", "Check it for anything private before you send it.")
              }, size = ButtonSize.Sm, variant = ButtonVariant.Secondary, icon = "ms:content_copy", fullWidth = true,
            )
          }
        }
      }
    }
  }
}
