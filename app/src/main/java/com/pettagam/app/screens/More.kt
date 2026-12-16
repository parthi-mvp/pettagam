package com.pettagam.app.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pettagam.app.App
import com.pettagam.app.BuildConfig
import com.pettagam.app.ai.aiReady
import com.pettagam.app.nav.Params
import com.pettagam.app.nav.router
import com.pettagam.app.reminders.useReminderPrefs
import com.pettagam.app.security.LOCK_AFTER
import com.pettagam.app.security.useAppLock
import com.pettagam.app.sms.isSmsPopupEnabled
import com.pettagam.app.sms.isSmsReadingAvailable
import com.pettagam.app.sync.refreshPending
import com.pettagam.app.sync.useSyncStatus
import com.pettagam.app.theme.ThemePreference
import com.pettagam.app.theme.paletteById
import com.pettagam.app.ui.Card
import com.pettagam.app.ui.Divider
import com.pettagam.app.ui.GroupLabel
import com.pettagam.app.ui.ListRow
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Variant

private val MODE_LABEL = mapOf("system" to "System", "light" to "Light", "dark" to "Dark")
private val SYNC_LABEL = mapOf(
  "off" to "Off · only on this phone", "idle" to "Google Drive", "syncing" to "Backing up…", "offline" to "Offline", "error" to "Backup problem",
  "locked" to "Locked · enter your sync password",
)

/** A captioned group of rows, settings style: small label above one card. */
@Composable
private fun Group(title: String, content: @Composable ColumnScope.() -> Unit) {
  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
    GroupLabel(title)
    Card(padded = false, gap = 0.dp) { Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp), content = content) }
  }
}

@Composable
fun MoreScreen(p: Params) {
  val lock = useAppLock
  val aiOn = aiReady()
  val reminders = useReminderPrefs
  val sync = useSyncStatus()

  LaunchedEffect(Unit) { refreshPending(App.db) }

  // A full page (back button, no tab bar), opened from the More button in the tab bar.
  Screen {
    Group("Money") {
      ListRow("Accounts", icon = "card", subtitle = "Banks, cards, loans and chits", onPress = { router.push("/accounts") })
      Divider()
      ListRow("Reports", icon = "pie", subtitle = "Spending by category and month", onPress = { router.push("/reports") })
      Divider()
      ListRow("Budgets", icon = "trend", subtitle = "Monthly limits and what’s left", onPress = { router.push("/budgets") })
      Divider()
      ListRow("Goals", icon = "ms:savings", subtitle = "Save towards a trip, a phone, a fund", onPress = { router.push("/goals") })
      Divider()
      ListRow("Categories", icon = "bag", subtitle = "Icons and colours for your spending", onPress = { router.push("/categories") })
      Divider()
      ListRow("Tags", icon = "tag", subtitle = "Trips, events and claims across categories", onPress = { router.push("/tags") })
      Divider()
      ListRow("Export", icon = "ms:ios_share", subtitle = "PDF statement or CSV, for any period", onPress = { router.push("/export") })
      if (aiOn) {
        Divider()
        ListRow("Ask your money", icon = "bulb", iconTone = "brass", subtitle = "Questions in plain words", onPress = { router.push("/ask") })
        Divider()
        ListRow("Tidy up with AI", icon = "list", iconTone = "brass", subtitle = "Fix categories and merchant names", onPress = { router.push("/ai-tidy") })
      }
      if (isSmsReadingAvailable) {
        Divider()
        ListRow("Import bank SMS", icon = "sms", iconTone = "brass", subtitle = "Turn alerts into entries", onPress = { router.push("/sms-import") })
        Divider()
        ListRow(
          "New bank SMS pop-up", icon = "mail", iconTone = "brass",
          subtitle = if (isSmsPopupEnabled()) "On · add as alerts arrive" else "Off",
          onPress = { router.push("/settings/sms") },
        )
      }
    }

    Group("Settings") {
      ListRow(
        "Appearance", icon = "sun",
        subtitle = "${paletteById(ThemePreference.palette).name} · ${MODE_LABEL[ThemePreference.preference]}",
        onPress = { router.push("/settings/appearance") },
      )
      Divider()
      val days = reminders.daysBefore
      ListRow(
        "Reminders", icon = "ms:notifications",
        subtitle = if (reminders.enabled) "On · ${if (days > 0) "$days day${if (days > 1) "s" else ""} before" else "on the day"}" else "Off",
        onPress = { router.push("/settings/reminders") },
      )
      Divider()
      ListRow(
        "App lock", icon = "lock",
        subtitle = if (lock.enabled) "On · ${LOCK_AFTER.find { it.value == lock.lockAfter }?.label?.lowercase()}" else "Off",
        onPress = { router.push("/settings/security") },
      )
      Divider()
      ListRow("AI assistant", icon = "bulb", subtitle = if (aiOn) "On" else "Off", onPress = { router.push("/settings/ai") })
      Divider()
      ListRow(
        "Backup", icon = "sync",
        subtitle = if (sync.state != "off" && sync.pending > 0) "${sync.pending} change(s) to back up" else SYNC_LABEL[sync.state],
        onPress = { router.push("/settings/sync") },
      )
    }

    if (BuildConfig.DEBUG) {
      Group("Developer") {
        ListRow("Developer tools", icon = "settings", subtitle = "Testing tools for this build", onPress = { router.push("/settings/developer") })
      }
    }

    Column(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
      Text("Pettagam ${BuildConfig.VERSION_NAME}", Modifier.fillMaxWidth(), Variant.Caption, align = TextAlign.Center)
    }
  }
}
