package com.pettagam.app.screens

import com.pettagam.app.ui.pressable
import com.pettagam.app.ui.glow
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Size
import com.pettagam.app.ui.IconTile
import com.pettagam.app.ui.GlowOrb
import com.pettagam.app.ui.FormPanel
import com.pettagam.app.theme.theme
import com.pettagam.app.theme.hex
import com.pettagam.app.components.Icon
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.IntrinsicSize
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

/** A captioned panel of rows: things you set, or run now and then. */
@Composable
private fun Group(title: String, content: @Composable ColumnScope.() -> Unit) = FormPanel(title) {
  Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp), content = content)
}

/** A page you open often, as a tile lit in its own colour. */
@Composable
private fun RowScope.Tile(title: String, subtitle: String, icon: String, color: String, path: String) {
  val tint = hex(color)
  Column(
    Modifier.weight(1f).fillMaxHeight().pressable(0.97f, label = "$title. $subtitle") { router.push(path) }.glow(tint).heightIn(min = 128.dp).padding(14.dp),
    Arrangement.SpaceBetween,
  ) {
    IconTile(icon, color = tint, size = 40)
    Column(Modifier.padding(top = 12.dp), Arrangement.spacedBy(2.dp)) {
      Text(title, weight = 600, size = Size.Lg, maxLines = 1)
      Text(subtitle, variant = Variant.Small, maxLines = 2)
    }
  }
}

/** The smaller pages, side by side: an icon and a name say enough. */
@Composable
private fun RowScope.SmallTile(title: String, icon: String, color: String, path: String) {
  val tint = hex(color)
  Column(
    Modifier.weight(1f).pressable(0.96f, label = title) { router.push(path) }.glow(tint).padding(horizontal = 8.dp, vertical = 14.dp),
    Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally,
  ) {
    IconTile(icon, color = tint, size = 36)
    Text(title, variant = Variant.Small, weight = 600, tone = Tone.Default, maxLines = 1)
  }
}

/** Two tiles side by side, as tall as the taller one. */
@Composable
private fun TilePair(content: @Composable RowScope.() -> Unit) = Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp), content = content)

@Composable
fun MoreScreen(p: Params) {
  val lock = useAppLock
  val aiOn = aiReady()
  val reminders = useReminderPrefs
  val sync = useSyncStatus()

  LaunchedEffect(Unit) { refreshPending(App.db) }

  // A full page (back button, no tab bar), opened from the More button in the tab bar.
  Screen {
    if (aiOn) Row(
      Modifier.fillMaxWidth().pressable(0.98f, label = "Ask your money") { router.push("/ask") }.glow(theme.primary, hero = true).padding(horizontal = 16.dp, vertical = 14.dp),
      Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
      GlowOrb("ms:auto_awesome", theme.primary, 76)
      Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
        Text("Ask your money", variant = Variant.Heading, maxLines = 1)
        Text("“How much did I spend on food this month?”", variant = Variant.Small, maxLines = 2)
      }
      Icon("chevronRight", 18, theme.primary)
    }

    GroupLabel("Money", Modifier.padding(top = 10.dp))
    TilePair {
      Tile("Accounts", "Banks, cards, loans and chits", "ms:account_balance", "#1D6FE0", "/accounts")
      Tile("Reports", "Spending by category and month", "ms:pie_chart", "#7A5AF8", "/reports")
    }
    TilePair {
      Tile("Budgets", "Monthly limits and what’s left", "ms:speed", "#E4572E", "/budgets")
      Tile("Goals", "Save towards a trip, a phone, a fund", "ms:savings", "#12A150", "/goals")
    }
    TilePair {
      Tile("Garage", "Insurance, PUC and what your vehicles cost", "ms:garage", "#0E7C86", "/garage")
      Tile("Categories", "Names, icons and colours for your entries", "ms:category", "#D6336C", "/categories")
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
      SmallTile("Tags", "tag", "#0E9AA7", "/tags")
      SmallTile("Export", "ms:ios_share", "#C98A0B", "/export")
    }

    Group("Smart tools") {
      if (aiOn) ListRow("Tidy up with AI", icon = "ms:auto_fix", iconColor = hex("#7A5AF8"), subtitle = "Fix categories and merchant names", onPress = { router.push("/ai-tidy") })
      if (isSmsReadingAvailable) {
        if (aiOn) Divider()
        ListRow("Import bank SMS", icon = "sms", iconColor = hex("#0E9AA7"), subtitle = "Turn alerts into entries", onPress = { router.push("/sms-import") })
        Divider()
        ListRow(
          "New bank SMS pop-up", icon = "ms:mark_chat_unread", iconColor = hex("#1D6FE0"),
          subtitle = if (isSmsPopupEnabled()) "On · add as alerts arrive" else "Off",
          onPress = { router.push("/settings/sms") },
        )
      }
      if (aiOn || isSmsReadingAvailable) Divider()
      ListRow("Check a statement", icon = "ms:fact_check", iconColor = hex("#7A5AF8"), subtitle = "Find payments that are missing here", onPress = { router.push("/statement") })
      Divider()
      ListRow("Gmail", icon = "ms:mail", iconColor = hex("#E4572E"), subtitle = "Payments your banks emailed about", onPress = { router.push("/settings/gmail") })
      Divider()
      ListRow("Zerodha Kite", icon = "ms:candlestick_chart", iconColor = hex("#12A150"), subtitle = "Your stocks and mutual funds", onPress = { router.push("/settings/kite") })
    }

    Group("Settings") {
      ListRow(
        "Appearance", icon = "ms:palette", iconColor = hex("#D6336C"),
        subtitle = "${paletteById(ThemePreference.palette).name} · ${MODE_LABEL[ThemePreference.preference]}",
        onPress = { router.push("/settings/appearance") },
      )
      Divider()
      val days = reminders.daysBefore
      ListRow(
        "Reminders", icon = "ms:notifications", iconColor = hex("#E4572E"),
        subtitle = if (reminders.enabled) "On · ${if (days > 0) "$days day${if (days > 1) "s" else ""} before" else "on the day"}" else "Off",
        onPress = { router.push("/settings/reminders") },
      )
      Divider()
      ListRow(
        "App lock", icon = "lock", iconColor = hex("#12A150"),
        subtitle = if (lock.enabled) "On · ${LOCK_AFTER.find { it.value == lock.lockAfter }?.label?.lowercase()}" else "Off",
        onPress = { router.push("/settings/security") },
      )
      Divider()
      ListRow("AI assistant", icon = "bulb", iconColor = hex("#C98A0B"), subtitle = if (aiOn) "On" else "Off", onPress = { router.push("/settings/ai") })
      Divider()
      ListRow(
        "Backup", icon = "ms:cloud_sync", iconColor = hex("#1D6FE0"),
        subtitle = if (sync.state != "off" && sync.pending > 0) "${sync.pending} change(s) to back up" else SYNC_LABEL[sync.state],
        onPress = { router.push("/settings/sync") },
      )
      Divider()
      ListRow("Erase everything", icon = "ms:delete_forever", iconColor = hex("#B23A2B"), subtitle = "Start fresh, like a new install", onPress = { router.push("/settings/reset") })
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
