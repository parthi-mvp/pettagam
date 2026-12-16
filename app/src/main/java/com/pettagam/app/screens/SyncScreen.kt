package com.pettagam.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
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
import com.pettagam.app.BuildConfig
import com.pettagam.app.components.BackupFileSection
import com.pettagam.app.components.DriveEncryptionSection
import com.pettagam.app.components.Icon
import com.pettagam.app.lib.dayMonth
import com.pettagam.app.lib.haptic
import com.pettagam.app.nav.Params
import com.pettagam.app.sync.DeviceInfo
import com.pettagam.app.sync.ListDevices
import com.pettagam.app.sync.connectDrive
import com.pettagam.app.sync.describeSyncError
import com.pettagam.app.sync.disconnectDrive
import com.pettagam.app.sync.listDevices
import com.pettagam.app.sync.refreshPending
import com.pettagam.app.sync.removeDevice
import com.pettagam.app.sync.syncNow
import com.pettagam.app.sync.useSyncStatus
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.DialogButton
import com.pettagam.app.ui.Divider
import com.pettagam.app.ui.FormSection
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.dialog
import com.pettagam.app.ui.toast
import kotlinx.coroutines.launch
import java.time.Instant

private fun ago(t: Long?): String {
  if (t == null || t == 0L) return "never"
  val m = Math.round((System.currentTimeMillis() - t) / 60_000.0)
  if (m < 1) return "just now"
  if (m < 60) return "$m min ago"
  if (m < 60 * 24) return "${Math.round(m / 60.0)} h ago"
  return dayMonth(t, year = false)
}

/**
 * Backup: data lives on this phone; Google Drive (the user's own, hidden app folder) is the optional
 * backup and the way to move to a new phone or use two. No Pettagam account or server.
 */
@Composable
fun SyncScreen(p: Params) {
  val c = theme
  val sync = useSyncStatus()
  var busy by remember { mutableStateOf(false) }

  LaunchedEffect(Unit) { runCatching { refreshPending(App.db) } }

  fun report(e: Throwable) {
    val d = describeSyncError(e.message ?: e.toString())
    haptic.error()
    toast.error(if (d.offline) "You’re offline" else "Couldn’t back up", if (d.offline) "Connect to the internet and try again." else d.message)
  }

  fun connect() {
    busy = true
    App.scope.launch {
      try {
        val email = connectDrive(App.db)
        if (email != null) {
          haptic.success()
          toast.success("Backing up to Google Drive", email)
        }
      } catch (e: Exception) {
        report(e)
      } finally {
        busy = false
      }
    }
  }

  fun backUp() {
    App.scope.launch {
      try {
        syncNow(App.db)
        haptic.success()
      } catch (e: Exception) {
        report(e)
      }
    }
  }

  fun disconnect() = dialog(
    "Stop backing up?", "Your data stays on this phone, and the last backup stays in your Google Drive.",
    listOf(DialogButton("Cancel", "cancel"), DialogButton("Stop", "destructive") { App.scope.launch { disconnectDrive(App.db) } }),
  )

  val on = sync.state != "off"
  val working = sync.state == "syncing" || busy

  Screen {
    // Where the data is, in one line, before anything else.
    Row(
      Modifier.fillMaxWidth().background(c.fill, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
      Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
      Icon("ms:smartphone", 22, c.fgMuted)
      Text("Your data is stored on this phone. There’s no Pettagam account and no server.", Modifier.weight(1f), Variant.Small)
    }

    if (on) {
      FormSection("Google Drive backup", card = true) {
        val trouble = sync.state == "error" || sync.state == "offline" || sync.state == "locked"
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
          Icon(if (trouble) "ms:cloud_off" else "ms:cloud_done", 20, if (trouble) c.warningFg else c.successFg)
          Column(Modifier.weight(1f)) {
            Text(
              when (sync.state) {
                "syncing" -> "Backing up…"
                "offline" -> "Offline"
                "error" -> "Backup problem"
                "locked" -> "Locked · enter your sync password below"
                else -> "Backed up ${ago(sync.lastSyncAt)}"
              },
              tone = Tone.Default, weight = 500,
            )
            Text(sync.account ?: "", variant = Variant.Caption, maxLines = 1)
          }
        }
        sync.error?.let { Text(it, variant = Variant.Small, tone = Tone.Danger) }
        if (BuildConfig.DEBUG && sync.detail != null) SelectionContainer { Text(sync.detail, variant = Variant.Caption) }
        if (sync.pending > 0) Text("${sync.pending} change(s) not backed up yet", variant = Variant.Small)
        Button(if (working) "Backing up…" else "Back up now", ::backUp, fullWidth = true, enabled = !working)
        Text(
          "Backs up a short while after each change, and when you open or leave the app. On another phone, connect the same Google account to bring everything over; both phones then stay in step.",
          variant = Variant.Caption,
        )
      }
    } else {
      FormSection("Back up to Google Drive", card = true) {
        Text(
          "Keep a copy in your own Google Drive, to restore on a new phone or use Pettagam on two. Already backed up from another phone? Connect the same account and it’s restored here.",
          variant = Variant.Small,
        )
        Button(if (busy) "Connecting…" else "Connect Google Drive", ::connect, fullWidth = true, enabled = !busy)
      }
    }

    if (on) DriveEncryptionSection(sync)

    if (on) Devices(sync.lastSyncAt)

    BackupFileSection()

    FormSection("What Pettagam can see in your Drive", card = true) {
      Text(
        "Only its own hidden backup folder. It can’t see, open or change any of your other files, and the backup isn’t visible in your Drive’s file list. You can remove it from Google Account → Data & privacy → Third-party apps.",
        variant = Variant.Small,
      )
    }

    if (on) Button("Stop backing up", ::disconnect, variant = ButtonVariant.Secondary, fullWidth = true)
  }
}

/**
 * Phones backing up to this Google account. Removing one deletes its files from Drive (after this
 * phone has taken in everything it wrote); a phone still in use just backs up again.
 */
@Composable
private fun Devices(lastSyncAt: Long?) {
  val c = theme
  var list by remember { mutableStateOf<ListDevices?>(null) }
  var failed by remember { mutableStateOf(false) }
  var removing by remember { mutableStateOf<String?>(null) }
  var reload by remember { mutableStateOf(0) }

  // Again after each backup, so this phone's own "last backup" stays current.
  LaunchedEffect(lastSyncAt, reload) {
    try {
      list = listDevices(App.db)
      failed = false
    } catch (e: kotlinx.coroutines.CancellationException) {
      throw e
    } catch (_: Exception) {
      failed = true
    }
  }

  fun remove(d: DeviceInfo) = dialog(
    "Remove ${d.name ?: "this device"}?",
    "Its backup files are deleted from your Drive. Everything it added stays here. If that phone is still in use, it will back up again the next time it opens Pettagam.",
    listOf(
      DialogButton("Cancel", "cancel"),
      DialogButton("Remove", "destructive") {
        removing = d.device
        App.scope.launch {
          try {
            removeDevice(App.db, d.device)
            haptic.success()
          } catch (e: Exception) {
            toast.error("Couldn’t remove it", describeSyncError(e.message ?: e.toString()).message)
          } finally {
            removing = null
            reload++
          }
        }
      },
    ),
  )

  FormSection("Devices", card = true) {
    val l = list
    if (failed) Text("Couldn’t load the list. Check your connection and try again.", variant = Variant.Small)
    else if (l == null) Text("Loading…", variant = Variant.Small)
    else l.devices.forEachIndexed { i, d ->
      val me = d.device == l.me
      Column {
        if (i > 0) Divider()
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
          Icon("ms:smartphone", 20, c.fgMuted)
          Column(Modifier.weight(1f)) {
            Text("${d.name ?: "Phone"}${if (me) " · this phone" else ""}", tone = Tone.Default, weight = 500, maxLines = 1)
            Text("Last backup ${ago(runCatching { Instant.parse(d.lastSeen).toEpochMilli() }.getOrNull())}", variant = Variant.Caption)
          }
          if (!me) Button(
            if (removing == d.device) "Removing…" else "Remove", { remove(d) },
            size = ButtonSize.Sm, variant = ButtonVariant.Secondary, enabled = removing == null,
          )
        }
      }
    }
  }
}
