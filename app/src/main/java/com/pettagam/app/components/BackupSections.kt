package com.pettagam.app.components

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
import com.pettagam.app.ui.Tone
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

/**
 * Backup to a file (no Google needed): encrypted with a password, handed to the share sheet.
 * Restore: pick the file, unlock it, see what's in it, then merge it in (never overwrites newer edits).
 */
@Composable
fun BackupFileSection() {
  // "idle" | "save" | "unlock" | "preview"
  var mode by remember { mutableStateOf("idle") }
  var busy by remember { mutableStateOf(false) }
  var lastSaved by remember { mutableStateOf<Long?>(null) }
  var picked by remember { mutableStateOf<Sealed?>(null) }
  var snapshot by remember { mutableStateOf<Snapshot?>(null) }
  var password by remember { mutableStateOf("") }
  val newPw = rememberNewPassword()

  LaunchedEffect(mode) { lastSaved = getSetting(App.db, "file_backup_at")?.toLongOrNull() }

  fun done() {
    mode = "idle"
    picked = null
    snapshot = null
    password = ""
    newPw.reset()
  }
  fun work(fn: suspend () -> Unit) {
    busy = true
    App.scope.launch {
      try {
        fn()
      } catch (e: Exception) {
        haptic.error()
        toast.error("Something went wrong", plain(e))
      } finally {
        busy = false
      }
    }
  }

  fun save() = work {
    saveBackupFile(App.db, newPw.value!!)
    haptic.success()
    done()
  }
  fun pick() = work {
    val file = pickBackupFile() ?: return@work
    picked = file
    mode = "unlock"
  }
  fun unlock() = work {
    snapshot = unlockBackupFile(picked!!, password)
    mode = "preview"
  }
  fun restore() = work {
    val n = restoreBackup(App.db, snapshot!!)
    haptic.success()
    toast.success(
      if (n > 0) "Backup restored" else "Already up to date",
      if (n > 0) "${enIN(n.toDouble())} record(s) added or updated" else "Everything in the file is already here",
    )
    done()
  }

  val counts = snapshot?.let { snapshotCounts(it) }

  FormSection("Backup file", card = true) {
    when (mode) {
      "idle" -> {
        Text("A password-protected copy you keep yourself: save it to Files, send it to yourself, or move it to a new phone. No Google account needed.", variant = Variant.Small)
        lastSaved?.let { Text("Last saved ${dayMonth(it)}", variant = Variant.Caption) }
        Button("Save a backup file", { mode = "save" }, fullWidth = true)
        Button(if (busy) "Opening…" else "Restore from a file", ::pick, variant = ButtonVariant.Secondary, fullWidth = true, enabled = !busy)
      }
      "save" -> {
        Text("Choose a password for this file. $FORGET_WARNING", variant = Variant.Small)
        newPw.Fields()
        Button(if (busy) "Encrypting…" else "Encrypt and share", ::save, fullWidth = true, enabled = !busy && newPw.value != null)
        Button("Cancel", ::done, variant = ButtonVariant.Secondary, fullWidth = true, enabled = !busy)
      }
      "unlock" -> {
        Text("Enter the password this backup was saved with.", variant = Variant.Small)
        Field(
          "Backup password", password, { password = it }, keyboard = KeyboardType.Password, capitalization = KeyboardCapitalization.None,
          autoCorrect = false, visual = PasswordVisualTransformation(), autoFocus = true,
        )
        Button(if (busy) "Unlocking…" else "Unlock", ::unlock, fullWidth = true, enabled = !busy && password.isNotEmpty())
        Button("Cancel", ::done, variant = ButtonVariant.Secondary, fullWidth = true, enabled = !busy)
      }
      else -> {
        Text("Saved ${dayMonth(snapshot?.exportedAt ?: 0L)}", tone = Tone.Default, weight = 500)
        counts?.let {
          Text(
            "${enIN(it.transactions.toDouble())} entries · ${it.accounts} accounts · ${it.investments} investments · ${it.budgets} budgets",
            variant = Variant.Small, tabular = true,
          )
        }
        Text("It’s merged with what’s on this phone: anything newer here stays, and restoring twice changes nothing.", variant = Variant.Caption)
        Button(if (busy) "Restoring…" else "Restore", ::restore, fullWidth = true, enabled = !busy)
        Button("Cancel", ::done, variant = ButtonVariant.Secondary, fullWidth = true, enabled = !busy)
      }
    }
  }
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
