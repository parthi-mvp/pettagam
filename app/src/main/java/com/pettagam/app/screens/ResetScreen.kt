package com.pettagam.app.screens

import android.app.ActivityManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.pettagam.app.App
import com.pettagam.app.components.Fact
import com.pettagam.app.lib.haptic
import com.pettagam.app.nav.Params
import com.pettagam.app.nav.router
import com.pettagam.app.sync.deleteDriveBackup
import com.pettagam.app.sync.describeSyncError
import com.pettagam.app.sync.useSyncStatus
import com.pettagam.app.theme.AppIcon
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.Field
import com.pettagam.app.ui.FormSection
import com.pettagam.app.ui.GlowHero
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.SwitchRow
import com.pettagam.app.ui.dialog
import kotlinx.coroutines.launch

private const val WORD = "RESET"

/** More → Erase everything: the app as it was on the day it was installed. */
@Composable
fun ResetScreen(@Suppress("UNUSED_PARAMETER") p: Params) {
  val sync = useSyncStatus()
  var drive by remember { mutableStateOf(false) }
  var typed by remember { mutableStateOf("") }
  var busy by remember { mutableStateOf(false) }

  fun erase() {
    busy = true
    App.scope.launch {
      try {
        // First, while this phone can still sign in: if it fails, nothing here has been touched.
        if (drive) deleteDriveBackup(App.db)
      } catch (e: Exception) {
        busy = false
        haptic.error()
        dialog("Nothing was erased", "The Google Drive backup couldn’t be deleted. ${describeSyncError(e.message ?: e.toString()).message}")
        return@launch
      }
      AppIcon.apply(App.ctx, "vault") // the launcher icon isn't part of the app's data
      // Android's own "clear storage": data, settings, keys and permissions all go, and the app closes.
      if (!App.ctx.getSystemService(ActivityManager::class.java).clearApplicationUserData()) {
        busy = false
        dialog("Couldn’t erase it from here", "Open Android’s Settings → Apps → Pettagam → Storage, and tap Clear storage.")
      }
    }
  }

  Screen {
    GlowHero("ms:delete_forever", theme.danger, "Erase everything", "Pettagam goes back to how it was when you installed it. This can’t be undone.")
    FormSection("What goes", card = true) {
      Fact("ms:receipt_long", "#E4572E", "Every account, entry, investment, budget, goal and category of yours on this phone.")
      Fact("ms:key", "#C98A0B", "Your settings, name, AI key, saved passwords, Gmail and Kite connections, and app lock.")
      Fact("ms:folder", "#12A150", "Backup files you saved in Downloads stay.")
    }
    FormSection("Keep a copy first", card = true) { Button("Save a backup file", { router.push("/settings/sync") }, variant = ButtonVariant.Secondary, fullWidth = true, icon = "ms:lock") }
    if (sync.account != null) FormSection("Google Drive", card = true) {
      SwitchRow(
        "Delete the Drive backup too", drive, { drive = it }, enabled = !busy,
        description = if (drive) "For every phone using ${sync.account}. A phone still in use backs up its own data again." else "The backup stays. If you connect Drive again, all the old data comes back.",
      )
    }
    FormSection("Confirm", card = true) {
      Field("Type $WORD to confirm", typed, { typed = it }, capitalization = KeyboardCapitalization.Characters, autoCorrect = false, imeAction = ImeAction.Done)
      Button("Erase everything", ::erase, variant = ButtonVariant.Danger, fullWidth = true, loading = busy, enabled = !busy && typed.trim().equals(WORD, true))
    }
  }
}
