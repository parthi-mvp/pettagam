package com.pettagam.app.sync

import java.io.IOException
import android.provider.MediaStore
import android.os.Build
import android.net.Uri
import android.content.ContentValues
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

/**
 * Backup to a file, for people without Google Drive (or who want their own copy): the whole database,
 * encrypted with a password, saved to Downloads (and shared from there, if you like).
 * Restoring merges it in field by field, so it never overwrites newer edits and is safe to repeat.
 */

class NotABackupError : Exception("This isn’t a Pettagam backup file")

/** Hand something already saved (or ours, through the FileProvider) to the share sheet, and wait for it to close. */
suspend fun shareUri(uri: Uri, name: String, mimeType: String, dialogTitle: String) {
  val send = Intent(Intent.ACTION_SEND).setType(mimeType).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
  send.clipData = ClipData.newRawUri(name, uri)
  ActivityHost.launch(ActivityResultContracts.StartActivityForResult(), Intent.createChooser(send, dialogTitle))
}

/**
 * Hand a file in the cache to the share sheet (FileProvider "<package>.files"), wait for it to close,
 * then remove our copy: it holds financial data.
 */
suspend fun shareFile(file: File, mimeType: String, dialogTitle: String) {
  try {
    shareUri(FileProvider.getUriForFile(App.ctx, "${App.ctx.packageName}.files", file), file.name, mimeType, dialogTitle)
  } finally {
    withContext(Dispatchers.IO) { if (file.exists()) file.delete() }
  }
}

/** What saving a backup file goes through, in order. */
enum class SaveStep { Collect, Encrypt, Write }

/** A backup file as it was saved: where, and the name it got (a second one the same day gets a number). */
data class SavedBackup(val uri: Uri, val name: String)

/** Encrypt everything with `password` and save it to Downloads. Null if the person cancelled (Android 8 and 9 ask where). */
suspend fun saveBackupFile(db: Db, password: String, onStep: (SaveStep) -> Unit = {}): SavedBackup? {
  onStep(SaveStep.Collect)
  // Off the main thread: a few years of entries is megabytes of JSON, and the progress must keep moving.
  val text = withContext(Dispatchers.Default) { buildSnapshot(db, deviceId(db)).toJson().toString() }
  onStep(SaveStep.Encrypt)
  val sealed = withContext(Dispatchers.Default) { seal(text, password, randomBytes) }
  val day = LocalDate.now().toString()
  val bytes = withContext(Dispatchers.Default) { sealed.toJson().toString().toByteArray() }
  onStep(SaveStep.Write)
  val saved = writeToDownloads("pettagam-backup-$day.json", bytes) ?: return null
  setSetting(db, "file_backup_at", System.currentTimeMillis().toString())
  return saved
}

private suspend fun writeToDownloads(name: String, bytes: ByteArray): SavedBackup? {
  val cr = App.ctx.contentResolver
  fun write(uri: Uri) = (cr.openOutputStream(uri) ?: throw IOException("Couldn’t write the file")).use { it.write(bytes) }
  // Before Android 10, writing to Downloads needs a storage permission; the system's "save as" screen doesn't.
  if (Build.VERSION.SDK_INT < 29) {
    val uri = ActivityHost.launch(ActivityResultContracts.CreateDocument("application/json"), name) ?: return null
    withContext(Dispatchers.IO) { write(uri) }
    return SavedBackup(uri, name)
  }
  return withContext(Dispatchers.IO) {
    val values = ContentValues().apply {
      put(MediaStore.Downloads.DISPLAY_NAME, name)
      put(MediaStore.Downloads.MIME_TYPE, "application/json")
      put(MediaStore.Downloads.IS_PENDING, 1)
    }
    val uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: throw IOException("Couldn’t create the file in Downloads")
    try {
      write(uri)
      cr.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
    } catch (e: Exception) {
      runCatching { cr.delete(uri, null, null) } // never leave half a backup that looks whole
      throw e
    }
    val real = cr.query(uri, arrayOf(MediaStore.Downloads.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    SavedBackup(uri, real ?: name)
  }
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
suspend fun unlockBackupFile(file: Sealed, password: String): Snapshot = withContext(Dispatchers.Default) {
  val parsed = try { JSONObject(open(file, password)) } catch (e: WrongPasswordError) { throw e } catch (_: Exception) { throw NotABackupError() }
  if (!isSnapshot(parsed)) throw NotABackupError()
  snapshotOf(parsed)
}

/** Merge a backup in. Returns how many rows changed here. `onRow`: see mergeIn. */
suspend fun restoreBackup(db: Db, snapshot: Snapshot, onRow: (Int, Int) -> Unit = { _, _ -> }): Int {
  val changed = mergeIn(db, snapshot, onRow)
  if (changed > 0) {
    emitChange("*")
    // With Drive on, other phones should get the restored rows too: their clocks aren't this phone's,
    // so only a snapshot carries them.
    requestSnapshot(db)
  }
  return changed
}
