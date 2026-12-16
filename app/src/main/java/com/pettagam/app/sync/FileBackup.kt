package com.pettagam.app.sync

import android.content.ClipData
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import com.pettagam.app.App
import com.pettagam.app.db.Db
import com.pettagam.app.db.deviceId
import com.pettagam.app.db.emitChange
import com.pettagam.app.db.setSetting
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Backup to a file, for people without Google Drive (or who want their own copy): the whole database,
 * encrypted with a password, handed to the share sheet (Files, a chat with yourself, email, USB…).
 * Restoring merges it in field by field, so it never overwrites newer edits and is safe to repeat.
 */

class NotABackupError : Exception("This isn’t a Pettagam backup file")

/**
 * Hand a file in the cache to the share sheet (FileProvider "<package>.files"), wait for it to close,
 * then remove our copy: it holds financial data.
 */
suspend fun shareFile(file: File, mimeType: String, dialogTitle: String) {
  try {
    val uri = FileProvider.getUriForFile(App.ctx, "${App.ctx.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND).setType(mimeType).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(file.name, uri)
    ActivityHost.launch(ActivityResultContracts.StartActivityForResult(), Intent.createChooser(send, dialogTitle))
  } finally {
    withContext(Dispatchers.IO) { if (file.exists()) file.delete() }
  }
}

/** Encrypt everything with `password` and open the share sheet with the file. */
suspend fun saveBackupFile(db: Db, password: String) {
  val snapshot = buildSnapshot(db, deviceId(db))
  val sealed = seal(snapshot.toJson().toString(), password, randomBytes)
  val day = LocalDate.now(ZoneOffset.UTC).toString() // the UTC date, as toISOString().slice(0, 10)
  val file = File(App.ctx.cacheDir, "pettagam-backup-$day.json")
  withContext(Dispatchers.IO) {
    if (file.exists()) file.delete()
    file.writeText(sealed.toJson().toString())
  }
  shareFile(file, "application/json", "Save your Pettagam backup")
  setSetting(db, "file_backup_at", System.currentTimeMillis().toString())
}

/** Let the user pick a backup file. Null if they cancel; NotABackupError for any other file. */
suspend fun pickBackupFile(): Sealed? {
  val uri = ActivityHost.launch(ActivityResultContracts.OpenDocument(), arrayOf("application/json", "application/octet-stream", "text/plain", "*/*")) ?: return null
  return try {
    val text = withContext(Dispatchers.IO) { App.ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) } }
    val parsed = JSONObject(text)
    if (!isSealed(parsed)) throw NotABackupError()
    sealedOf(parsed)
  } catch (e: Exception) {
    throw e as? NotABackupError ?: NotABackupError()
  }
}

/** Decrypt a picked file (WrongPasswordError if the password is wrong). */
suspend fun unlockBackupFile(file: Sealed, password: String): Snapshot {
  val parsed = try { JSONObject(open(file, password)) } catch (e: WrongPasswordError) { throw e } catch (_: Exception) { throw NotABackupError() }
  if (!isSnapshot(parsed)) throw NotABackupError()
  return snapshotOf(parsed)
}

/** Merge a backup in. Returns how many rows changed here. */
suspend fun restoreBackup(db: Db, snapshot: Snapshot): Int {
  val changed = mergeIn(db, snapshot)
  if (changed > 0) {
    emitChange("*")
    // With Drive on, other phones should get the restored rows too: their clocks aren't this phone's,
    // so only a snapshot carries them.
    requestSnapshot(db)
  }
  return changed
}
