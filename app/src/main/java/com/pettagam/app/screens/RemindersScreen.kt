package com.pettagam.app.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pettagam.app.App
import com.pettagam.app.db.useLiveQuery
import com.pettagam.app.lib.dateLabel
import com.pettagam.app.lib.money
import com.pettagam.app.nav.Params
import com.pettagam.app.nav.router
import com.pettagam.app.reminders.allowNotifications
import com.pettagam.app.reminders.collectDues
import com.pettagam.app.reminders.useReminderPrefs
import com.pettagam.app.ui.Card
import com.pettagam.app.ui.Chips
import com.pettagam.app.ui.Choice
import com.pettagam.app.ui.DialogButton
import com.pettagam.app.ui.Divider
import com.pettagam.app.ui.Empty
import com.pettagam.app.ui.FormSection
import com.pettagam.app.ui.ListRow
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.SwitchRow
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.dialog
import kotlinx.coroutines.launch

private val LEAD = listOf(Choice("0", "On the day"), Choice("1", "1 day before"), Choice("2", "2 days before"), Choice("3", "3 days before"))
private val HOURS = listOf(Choice("8", "8 AM"), Choice("9", "9 AM"), Choice("13", "1 PM"), Choice("19", "7 PM"))

@Composable
fun RemindersScreen(p: Params) {
  val prefs = useReminderPrefs
  val dues = useLiveQuery(listOf("accounts", "transactions", "investments", "investment_entries", "vehicles")) { d -> collectDues(d) }.data
  val upcoming = (dues ?: emptyList()).filter { prefs.bills || it.verb == "due" || it.leads != null }.sortedBy { it.date }.take(12)

  fun toggle(on: Boolean) {
    App.scope.launch {
      if (on && !allowNotifications()) {
        dialog(
          "Notifications are off for Pettagam", "Allow notifications in your phone settings to get bill reminders.",
          listOf(
            DialogButton("Not now", "cancel"),
            DialogButton("Open settings") {
              App.ctx.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", App.ctx.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
              )
            },
          ),
        )
        return@launch
      }
      prefs.set(enabled = on)
    }
  }

  Screen {
    FormSection(card = true) {
      SwitchRow(
        "Remind me before bills are due", prefs.enabled, ::toggle,
        description = "Card bills, loan EMIs, SIPs, premiums, chit installments, maturing deposits and your vehicles’ papers, as a notification on this phone. Works offline.",
      )
    }

    if (prefs.enabled) {
      FormSection("When", card = true) {
        Chips(LEAD, prefs.daysBefore.toString(), { prefs.set(daysBefore = it.toInt()) })
        Chips(HOURS, prefs.hour.toString(), { prefs.set(hour = it.toInt()) })
        Text("Bills that must be paid also get a reminder on the day itself.", variant = Variant.Small)
      }
      FormSection(card = true) {
        SwitchRow(
          "Subscriptions and regular bills too", prefs.bills, { prefs.set(bills = it) },
          description = "Netflix, rent, phone recharges: payments Pettagam spotted repeating. A heads-up only.",
        )
      }
    }

    Column(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.spacedBy(6.dp)) {
      Text("Coming up", variant = Variant.Label)
      if (upcoming.isNotEmpty()) {
        Card(padded = false, gap = 0.dp) {
          Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)) {
            upcoming.forEachIndexed { i, d ->
              if (i > 0) Divider()
              ListRow(
                d.label,
                icon = if (d.verb == "due" || d.leads != null) "calendar" else "repeat",
                subtitle = "${if (d.verb == "due" || d.verb == "is due") "Due" else if (d.verb == "expires") "Expires" else "Expected"} ${dateLabel(d.date)}",
                right = d.amount?.takeIf { it != 0.0 }?.let { money(it) },
                onPress = { router.push(d.url) },
              )
            }
          }
        }
      } else {
        Empty("Nothing with a due date yet. Add the payment due day to a credit card, or the EMI day to a loan, in Accounts.", art = "calendar")
      }
    }
  }
}
