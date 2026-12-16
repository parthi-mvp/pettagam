package com.pettagam.app.components

import com.pettagam.app.sync.shareUri
import com.pettagam.app.sync.SavedBackup
import com.pettagam.app.ui.rememberSheetRef
import com.pettagam.app.ui.glow
import com.pettagam.app.ui.Size
import com.pettagam.app.ui.Sheet
import com.pettagam.app.ui.GlowOrb
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.theme.theme
import com.pettagam.app.sync.SaveStep
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.Alignment
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.pettagam.app.App
import com.pettagam.app.db.getSetting
import com.pettagam.app.lib.dayMonth
import com.pettagam.app.lib.enIN
import com.pettagam.app.lib.haptic
import com.pettagam.app.sync.NotABackupError
import com.pettagam.app.sync.Sealed
import com.pettagam.app.sync.Snapshot
import com.pettagam.app.sync.SyncStatus
import com.pettagam.app.sync.WrongPasswordError
import com.pettagam.app.sync.describeSyncError
import com.pettagam.app.sync.disableDriveEncryption
import com.pettagam.app.sync.enableDriveEncryption
import com.pettagam.app.sync.pickBackupFile
import com.pettagam.app.sync.resetDriveBackup
import com.pettagam.app.sync.restoreBackup
import com.pettagam.app.sync.saveBackupFile
import com.pettagam.app.sync.snapshotCounts
import com.pettagam.app.sync.unlockBackupFile
import com.pettagam.app.sync.unlockDriveEncryption
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.DialogButton
import com.pettagam.app.ui.Field
import com.pettagam.app.ui.FormSection
import com.pettagam.app.ui.SwitchRow
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.dialog
import com.pettagam.app.ui.toast
import kotlinx.coroutines.launch

private const val MIN_PASSWORD = 8
private const val FORGET_WARNING = "There’s no way to recover it: without this password, the backup can’t be opened by anyone, including you."

/** A new password, typed twice. `value` is the password once both match and it's long enough, else null. */
private class NewPassword(first: MutableState<String>, second: MutableState<String>) {
  var pw by first
  var again by second
  val error get() = if (pw.isNotEmpty() && pw.length < MIN_PASSWORD) "At least $MIN_PASSWORD characters" else if (again.isNotEmpty() && again != pw) "The two passwords don’t match" else null
  val value get() = if (error == null && pw.length >= MIN_PASSWORD && again == pw) pw else null
  fun reset() { pw = ""; again = "" }

  @Composable
  fun Fields() {
    Field(
      "Password", pw, { pw = it }, error = if (pw.isNotEmpty() && pw.length < MIN_PASSWORD) error else null,
      keyboard = KeyboardType.Password, capitalization = KeyboardCapitalization.None, autoCorrect = false, visual = PasswordVisualTransformation(),
    )
    Field(
      "Type it again", again, { again = it }, error = if (again.isNotEmpty() && again != pw) error else null,
      keyboard = KeyboardType.Password, capitalization = KeyboardCapitalization.None, autoCorrect = false, visual = PasswordVisualTransformation(),
    )
  }
}

@Composable
// Passwords stay in memory only (never in saved instance state, which the system keeps outside the app).
private fun rememberNewPassword() = NewPassword(remember { mutableStateOf("") }, remember { mutableStateOf("") })

private fun plain(e: Throwable): String? = when (e) {
  is WrongPasswordError -> "Wrong password"
  is NotABackupError -> e.message
  else -> describeSyncError(e.message ?: e.toString()).message
}

/** Where the save or restore sheet is: typing (Password, Unlock, Preview), working (Saving, Unlocking, Restoring) or done. */
private enum class Stage { Password, Saving, Saved, Unlock, Unlocking, Preview, Restoring, Restored }

/**
 * Backup to a file (no Google needed): encrypted with a password, saved to Downloads.
 * Restore: pick the file, unlock it, see what's in it, then merge it in (never overwrites newer edits).
 * Both run in a sheet that shows each step as it happens. Closing it doesn't stop the work; a toast says how it went.
 */
@Composable
fun BackupFileSection() {
  val sheet = rememberSheetRef()
  var stage by remember { mutableStateOf(Stage.Password) }
  var busy by remember { mutableStateOf(false) }
  var lastSaved by remember { mutableStateOf<Long?>(null) }
  var picked by remember { mutableStateOf<Sealed?>(null) }
  var snapshot by remember { mutableStateOf<Snapshot?>(null) }
  var password by remember { mutableStateOf("") }
  var wrong by remember { mutableStateOf<String?>(null) }
  var step by remember { mutableStateOf(SaveStep.Collect) }
  var rows by remember { mutableStateOf(0 to 0) }
  var restored by remember { mutableIntStateOf(0) }
  var saved by remember { mutableStateOf<SavedBackup?>(null) }
  val newPw = rememberNewPassword()

  LaunchedEffect(stage) { lastSaved = getSetting(App.db, "file_backup_at")?.toLongOrNull() }

  fun clear() {
    picked = null
    snapshot = null
    password = ""
    wrong = null
    newPw.reset()
  }
  /** Runs `fn`; a failure returns the sheet to `back`, where it can be tried again. */
  fun work(back: Stage, fn: suspend () -> Unit) {
    busy = true
    App.scope.launch {
      try {
        fn()
        if (!sheet.visible) clear()
      } catch (e: Exception) {
        haptic.error()
        stage = back
        if (e is WrongPasswordError && sheet.visible) wrong = "Wrong password" else toast.error("Something went wrong", plain(e))
        if (!sheet.visible) clear()
      } finally {
        busy = false
      }
    }
  }

  fun save() {
    val pw = newPw.value ?: return
    stage = Stage.Saving
    work(Stage.Password) {
      val file = saveBackupFile(App.db, pw) { step = it }
      saved = file
      stage = if (file != null) Stage.Saved else Stage.Password
      if (file != null) {
        haptic.success()
        if (!sheet.visible) toast.success("Backup saved in Downloads", file.name)
      }
    }
  }
  fun pick() = work(Stage.Unlock) {
    val file = pickBackupFile() ?: return@work
    clear()
    picked = file
    stage = Stage.Unlock
    sheet.present()
  }
  fun unlock() {
    val file = picked ?: return
    wrong = null
    stage = Stage.Unlocking
    work(Stage.Unlock) {
      snapshot = unlockBackupFile(file, password)
      stage = Stage.Preview
    }
  }
  fun restore() {
    val snap = snapshot ?: return
    rows = 0 to 0
    stage = Stage.Restoring
    work(Stage.Preview) {
      // Every 20th row is smooth enough; a redraw for each of thousands would slow the restore itself.
      restored = restoreBackup(App.db, snap) { done, total -> if (done % 20 == 0 || done == total) rows = done to total }
      haptic.success()
      stage = Stage.Restored
      if (!sheet.visible) toast.success(if (restored > 0) "Backup restored" else "Already up to date")
    }
  }

  FormSection("Backup file", card = true) {
    Text("A password-protected copy you keep yourself, saved in Downloads. Use it to move to a new phone. No Google account needed.", variant = Variant.Small)
    lastSaved?.let { Text("Last saved ${dayMonth(it)}", variant = Variant.Caption) }
    val working = stage == Stage.Saving || stage == Stage.Unlocking || stage == Stage.Restoring
    if (busy && working) Button("Show progress", { sheet.present() }, variant = ButtonVariant.Tinted, fullWidth = true)
    else {
      Button("Save a backup file", { clear(); stage = Stage.Password; sheet.present() }, fullWidth = true, icon = "ms:lock", enabled = !busy)
      Button("Restore from a file", ::pick, variant = ButtonVariant.Secondary, fullWidth = true, icon = "ms:restore", loading = busy, enabled = !busy)
    }
  }

  val title = when (stage) {
    Stage.Password, Stage.Saving, Stage.Saved -> "Save a backup"
    else -> "Restore a backup"
  }
  Sheet(sheet, title = title, scrollable = true, full = true, onDismiss = { if (!busy) clear() }) {
    when (stage) {
      Stage.Password -> {
        Text("Choose a password for this file. $FORGET_WARNING", variant = Variant.Small)
        newPw.Fields()
        Button("Encrypt and save", ::save, size = ButtonSize.Lg, fullWidth = true, enabled = newPw.value != null)
      }
      Stage.Saving -> WorkProgress(
        "ms:lock", "Saving your backup", "Keep the app open; this takes a few seconds.", step.ordinal / SaveStep.entries.size.toFloat(),
        listOf("Collecting your data", "Locking it with your password", "Saving it in Downloads"), step.ordinal, "ms:receipt_long",
      )
      Stage.Saved -> Finished(
        "Backup saved", "${saved?.name}\nIt’s in this phone’s Downloads. Keep a copy somewhere else too, in case you lose the phone.",
        extra = {
          Button(
            "Share a copy", { saved?.let { f -> App.scope.launch { runCatching { shareUri(f.uri, f.name, "application/json", "Share your Pettagam backup") } } } },
            size = ButtonSize.Lg, variant = ButtonVariant.Secondary, fullWidth = true, icon = "ms:ios_share",
          )
        },
      ) { sheet.dismiss() }
      Stage.Unlock -> {
        Text("Enter the password this backup was saved with.", variant = Variant.Small)
        Field(
          "Backup password", password, { password = it; wrong = null }, error = wrong, keyboard = KeyboardType.Password, capitalization = KeyboardCapitalization.None,
          autoCorrect = false, visual = PasswordVisualTransformation(), autoFocus = true,
        )
        Button("Unlock", ::unlock, size = ButtonSize.Lg, fullWidth = true, enabled = password.isNotEmpty())
      }
      Stage.Unlocking -> WorkProgress("ms:lock_open", "Opening the backup", "Checking the password takes a moment, on purpose: it’s what makes guessing slow.", null, RESTORE_STEPS, 0, "ms:receipt_long")
      Stage.Preview -> {
        val snap = snapshot
        if (snap != null) {
          val n = remember(snap) { snapshotCounts(snap) }
          Text("Saved ${dayMonth(snap.exportedAt)}", weight = 600, size = Size.Lg)
          Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            for ((label, count) in listOf("Entries" to n.transactions, "Accounts" to n.accounts, "Investments" to n.investments, "Budgets" to n.budgets)) {
              Column(Modifier.weight(1f).glow(theme.primary).padding(horizontal = 6.dp, vertical = 12.dp), Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally) {
                Text(enIN(count.toDouble()), Modifier.fillMaxWidth(), weight = 600, px = 18, line = 24, align = TextAlign.Center, tabular = true, fit = true)
                Text(label, Modifier.fillMaxWidth(), Variant.Caption, align = TextAlign.Center, fit = true)
              }
            }
          }
        }
        Text("It’s merged with what’s on this phone: anything newer here stays, and restoring twice changes nothing.", variant = Variant.Small)
        Button("Restore", ::restore, size = ButtonSize.Lg, fullWidth = true, icon = "ms:restore")
      }
      Stage.Restoring -> {
        val (done, total) = rows
        WorkProgress(
          "ms:restore", "Restoring", if (total > 0) "${enIN(done.toDouble())} of ${enIN(total.toDouble())} records" else "Getting ready…",
          if (total > 0) done / total.toFloat() else null, RESTORE_STEPS, 1, "ms:receipt_long",
        )
      }
      Stage.Restored -> Finished(
        if (restored > 0) "Backup restored" else "Already up to date",
        if (restored > 0) "${enIN(restored.toDouble())} record(s) added or updated" else "Everything in the file is already here",
      ) { sheet.dismiss() }
    }
  }
}

private val RESTORE_STEPS = listOf("Opening the file", "Merging your records")

@Composable
private fun Finished(title: String, detail: String, extra: (@Composable () -> Unit)? = null, onDone: () -> Unit) {
  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
    GlowOrb("check", theme.success, 108)
    Text(title, variant = Variant.Heading)
    Text(detail, variant = Variant.Small, align = TextAlign.Center, tabular = true)
  }
  extra?.invoke()
  Button("Done", onDone, size = ButtonSize.Lg, fullWidth = true)
}

/** "Encrypt my Drive backup": turn on (new sync password), unlock on another phone, turn off, or reset. */
@Composable
fun DriveEncryptionSection(sync: SyncStatus) {
  var turningOn by remember { mutableStateOf(false) }
  var busy by remember { mutableStateOf(false) }
  var password by remember { mutableStateOf("") }
  val newPw = rememberNewPassword()

  fun work(ok: String, fn: suspend () -> Unit) {
    busy = true
    App.scope.launch {
      try {
        fn()
        haptic.success()
        toast.success(ok)
        turningOn = false
        password = ""
        newPw.reset()
      } catch (e: Exception) {
        haptic.error()
        val msg = if (e.message == "VAULT_EXISTS") "Another phone just turned it on. Enter that password instead." else plain(e)
        toast.error("Couldn’t change encryption", msg)
      } finally {
        busy = false
      }
    }
  }

  if (sync.state == "locked") {
    FormSection("Encrypted backup", card = true) {
      Text("This Drive backup is encrypted. Enter the sync password you chose on your other phone to keep syncing here.", variant = Variant.Small)
      Field(
        "Sync password", password, { password = it }, keyboard = KeyboardType.Password, capitalization = KeyboardCapitalization.None,
        autoCorrect = false, visual = PasswordVisualTransformation(),
      )
      Button(
        if (busy) "Unlocking…" else "Unlock", { work("Unlocked · syncing") { unlockDriveEncryption(App.db, password) } },
        fullWidth = true, enabled = !busy && password.isNotEmpty(),
      )
      Button(
        "Forgot the password?",
        {
          dialog(
            "Start the Drive backup afresh?",
            "Every Pettagam file in your Drive is deleted, then this phone backs up again, unencrypted. Your data on this phone stays. Other phones back up again when they next sync.",
            listOf(
              DialogButton("Cancel", "cancel"),
              DialogButton("Start afresh", "destructive") { work("Drive backup started afresh") { resetDriveBackup(App.db) } },
            ),
          )
        },
        variant = ButtonVariant.Secondary, fullWidth = true, enabled = !busy,
      )
    }
    return
  }

  FormSection("Encryption", card = true) {
    SwitchRow(
      "Encrypt my Drive backup", sync.encrypted || turningOn,
      { on ->
        if (on) turningOn = true
        else if (turningOn) turningOn = false
        else dialog(
          "Turn off encryption?", "Your phones rewrite their Drive backup unencrypted.",
          listOf(DialogButton("Cancel", "cancel"), DialogButton("Turn off", "destructive") { work("Encryption turned off") { disableDriveEncryption(App.db) } }),
        )
      },
      description = "End-to-end: only your phones can read it, not even Google. Each phone asks for the sync password once.",
      enabled = !busy,
    )
    if (turningOn && !sync.encrypted) {
      Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
        Text("Choose a sync password. $FORGET_WARNING", variant = Variant.Small)
        newPw.Fields()
        Button(
          if (busy) "Encrypting…" else "Turn on encryption", { work("Drive backup encrypted") { enableDriveEncryption(App.db, newPw.value!!) } },
          fullWidth = true, enabled = !busy && newPw.value != null,
        )
      }
    }
  }
}
