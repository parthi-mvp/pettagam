package com.pettagam.app.sync

import android.os.Build
import com.pettagam.app.BuildConfig
import com.pettagam.app.App
import com.pettagam.app.db.Db
import com.pettagam.app.db.Row
import com.pettagam.app.db.SYNCED_TABLES
import com.pettagam.app.db.deviceId
import com.pettagam.app.db.emitChange
import com.pettagam.app.db.getSetting
import com.pettagam.app.db.int
import com.pettagam.app.db.setSetting
import com.pettagam.app.security.SecureStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import org.json.JSONObject
import java.time.Instant
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Backup and multi-device sync through the user's own Google Drive (hidden app folder), no server.
 *
 * Every column of every row merges on its own clock (sync/Crdt.kt), so edits made on different
 * phones, to different fields of one entry, all survive, and every phone ends up the same.
 * Each phone writes only its own files (sync/DrivePlan.kt):
 *  - after edits, a small change file log-<device>-<seq>.json with just the fields it changed;
 *  - every 50 change files, a full snapshot pettagam-<device>.json, then it deletes its older change
 *    files (keeping the newest 20), so a new phone reads one snapshot rather than years of changes.
 * A sync asks Drive only for files changed since the last look, applies other phones' new change files
 * in order (their snapshot first when it has never seen the phone, or some files were cleaned up),
 * then uploads its own changes. Phones never write the same file, so no upload overwrites another.
 *
 * Optional end-to-end encryption ("Encrypt my Drive backup"): a sync password, entered once on each
 * phone. VAULT_FILE holds its salt and a check value; the derived key stays in this phone's secure
 * storage. Every file a phone writes is then AES-256-GCM encrypted (sync/Vault.kt).
 */
data class SyncStatus(
  /** off = Google Drive not connected (data only on this phone). locked = Drive backup is encrypted and this phone doesn't have the sync password yet. */
  val state: String = "off",
  /** "Encrypt my Drive backup" is on for this account. */
  val encrypted: Boolean = false,
  /** Changes on this phone not backed up yet. */
  val pending: Int = 0,
  val lastSyncAt: Long? = null,
  /** The Google account backing up to, or null. */
  val account: String? = null,
  /** A plain sentence for people (describeSyncError); null when fine or just offline. */
  val error: String? = null,
  /** The raw error, for development builds only. */
  val detail: String? = null,
)

@Volatile private var status = SyncStatus()
private val listeners = CopyOnWriteArraySet<(SyncStatus) -> Unit>()

fun getSyncStatus() = status
fun onSyncStatus(l: (SyncStatus) -> Unit): () -> Unit {
  listeners.add(l)
  return { listeners.remove(l) }
}
private fun setStatus(patch: SyncStatus.() -> SyncStatus) {
  val s = synchronized(listeners) { status.patch().also { status = it } }
  listeners.forEach { it(s) }
}

/** Rows this phone changed since its last upload (its own clocks newer than the upload mark). */
suspend fun pendingCount(db: Db): Int {
  val me = deviceId(db)
  val mark = getSetting(db, "drive_up_clock")
  return db.first("SELECT COUNT(DISTINCT tbl || '|' || row_id) AS n FROM field_clock WHERE hlc > ? AND hlc LIKE ?", listOf(mark ?: "", "%-$me"))?.int("n") ?: 0
}

/** This phone's model, written on its files so the devices list can name it ("Samsung SM-S918B"). */
private fun deviceName(): String {
  val brand = Build.BRAND?.takeIf { it.isNotEmpty() }?.let { it[0].uppercase() + it.substring(1) }
  return listOfNotNull(brand, Build.MODEL?.takeIf { it.isNotEmpty() }).joinToString(" ").take(60).ifEmpty { "Android phone" }
}

private data class OwnSnapshot(val id: String, val seq: Int)

private suspend fun readApplied(db: Db): MutableMap<String, Int> {
  val o = getSetting(db, "drive_applied")?.let { JSONObject(it) } ?: return mutableMapOf()
  return o.keys().asSequence().associateWith { o.getInt(it) }.toMutableMap()
}
private suspend fun writeApplied(db: Db, v: Map<String, Int>) = setSetting(db, "drive_applied", JSONObject(v).toString())
private suspend fun readOwn(db: Db): OwnSnapshot? =
  getSetting(db, "drive_own_snapshot")?.let { JSONObject(it) }?.takeIf { it.has("id") }?.let { OwnSnapshot(it.getString("id"), it.getInt("seq")) }
private suspend fun writeOwn(db: Db, v: OwnSnapshot) = setSetting(db, "drive_own_snapshot", JSONObject().put("id", v.id).put("seq", v.seq).toString())

// ---- Encryption ("Encrypt my Drive backup") ----

private const val KEY_STORE = "pettagam_drive_key"
private const val VAULT_CHECK = "pettagam-vault"

private class VaultLockedError : Exception("VAULT_LOCKED")

private fun storedKey() = SecureStore.getItem(KEY_STORE)?.let(::fromBase64)
private suspend fun vaultOn(db: Db) = getSetting(db, "drive_vault") == "1"

/** A downloaded file as plain data: decrypted when it's encrypted (locked without the key). */
private suspend fun readFile(id: String): Snapshot? {
  val raw = download(id) ?: return null
  if (!isKeySealed(raw)) return snapshotOf(raw as JSONObject)
  val key = storedKey() ?: throw VaultLockedError()
  return snapshotOf(JSONObject(openWithKey(keySealedOf(raw as JSONObject), key)))
}

/** The text to upload: encrypted while encryption is on (never plain without the key). */
private suspend fun fileBody(db: Db, data: Snapshot): String {
  val json = data.toJson().toString()
  if (!vaultOn(db)) return json
  val key = storedKey() ?: throw VaultLockedError()
  return sealWithKey(json, key, randomBytes).toJson().toString()
}

/**
 * Write a full snapshot on the next sync; `purge` then removes ALL of this phone's change files (not
 * just old ones), e.g. so plain ones don't stay once encryption is turned on.
 */
suspend fun requestSnapshot(db: Db, purge: Boolean = false) {
  readOwn(db)?.let { writeOwn(db, it.copy(seq = -SNAPSHOT_EVERY)) }
  if (purge) setSetting(db, "drive_purge", "1")
}

/** Turn encryption on for this Google account with a new sync password. */
suspend fun enableDriveEncryption(db: Db, password: String) {
  if (findByName(VAULT_FILE) != null) throw Exception("VAULT_EXISTS")
  val salt = randomBytes(16)
  val key = deriveKey(password, salt)
  val vault = JSONObject().put("salt", toBase64(salt)).put("kdf", KDF.toJson()).put("check", sealWithKey(VAULT_CHECK, key, randomBytes).toJson())
  upload(VAULT_FILE, vault.toString())
  SecureStore.setItem(KEY_STORE, toBase64(key))
  setSetting(db, "drive_vault", "1")
  requestSnapshot(db, true)
  syncNow(db)
}

/** On another phone: enter the sync password (WrongPasswordError if it doesn't match). */
suspend fun unlockDriveEncryption(db: Db, password: String) {
  val f = findByName(VAULT_FILE)
  val vault = (if (f != null) download(f.id) else null) as? JSONObject ?: throw Exception("VAULT_GONE")
  val k = vault.getJSONObject("kdf")
  val key = deriveKey(password, fromBase64(vault.getString("salt")), Kdf(k.getInt("N"), k.getInt("r"), k.getInt("p")))
  if (openWithKey(keySealedOf(vault.getJSONObject("check")), key) != VAULT_CHECK) throw WrongPasswordError()
  SecureStore.setItem(KEY_STORE, toBase64(key))
  setSetting(db, "drive_vault", "1")
  requestSnapshot(db, true)
  syncNow(db)
}

/** Turn encryption off for the account: this phone rewrites its files plain; the others follow. */
suspend fun disableDriveEncryption(db: Db) {
  findByName(VAULT_FILE)?.let { remove(it.id) }
  setSetting(db, "drive_vault", null)
  requestSnapshot(db, true)
  syncNow(db)
}

private const val READ_FROM_ACCOUNT = "DELETE FROM settings WHERE key IN ('drive_applied', 'drive_listed_until', 'drive_own_snapshot', 'drive_vault', 'drive_purge')"

/**
 * Forgot the sync password: delete every Pettagam file in this Drive and back up afresh from this
 * phone (unencrypted). Other phones keep their own data and back up again once they sync.
 */
suspend fun resetDriveBackup(db: Db) {
  for (f in listFiles()) remove(f.id)
  findByName(VAULT_FILE)?.let { remove(it.id) }
  SecureStore.deleteItem(KEY_STORE)
  db.run(READ_FROM_ACCOUNT)
  setStatus { copy(encrypted = false) }
  syncNow(db)
}

/** Delete every Pettagam file in this Drive and stop backing up, so this phone doesn't write them again. */
suspend fun deleteDriveBackup(db: Db) {
  synchronized(lock) { running }?.join()
  for (f in listFiles()) remove(f.id)
  findByName(VAULT_FILE)?.let { remove(it.id) }
  disconnectDrive(db)
}

/** Load the stored account, last backup time and pending count into the status (on start, after edits). */
suspend fun refreshPending(db: Db) {
  val account = getSetting(db, "drive_account")
  val last = getSetting(db, "last_sync_at")
  val pending = pendingCount(db)
  val encrypted = vaultOn(db)
  setStatus {
    copy(
      account = account, encrypted = encrypted, pending = pending, lastSyncAt = last?.toLongOrNull(),
      state = if (state == "syncing") state else if (account != null) (if (state == "off") "idle" else state) else "off",
    )
  }
}

private val lock = Any()
private var running: Deferred<Unit>? = null

/** Back up now: pull other phones' changes, then upload this phone's snapshot. No-op when Drive is off. */
suspend fun syncNow(db: Db) {
  // One at a time; a second call while one runs waits for it instead of racing it.
  val job = synchronized(lock) {
    running ?: App.scope.async(Dispatchers.IO) {
      try {
        run(db)
      } finally {
        synchronized(lock) { running = null }
      }
    }.also { running = it }
  }
  job.await()
}

private fun message(e: Throwable) = e.message ?: e.toString()

private suspend fun run(db: Db) {
  val account = getSetting(db, "drive_account")
  if (account == null) {
    val pending = pendingCount(db)
    setStatus { copy(state = "off", account = null, pending = pending) }
    return
  }
  setStatus { copy(state = "syncing", account = account, error = null, detail = null) }
  try {
    val me = deviceId(db)
    // Encryption turned on or off from another phone? (One small lookup; keeps every phone in step.)
    val vault = findByName(VAULT_FILE) != null
    if (vault != vaultOn(db)) {
      setSetting(db, "drive_vault", if (vault) "1" else null)
      if (!vault || storedKey() != null) requestSnapshot(db, true)
    }
    setStatus { copy(encrypted = vault) }
    val merged = pull(db, me)
    if (merged > 0) emitChange("*")
    push(db, me)
    val now = System.currentTimeMillis()
    setSetting(db, "last_sync_at", now.toString())
    val pending = pendingCount(db)
    setStatus { copy(state = "idle", lastSyncAt = now, pending = pending) }
  } catch (e: CancellationException) {
    throw e
  } catch (e: Exception) {
    val msg = message(e)
    val d = describeSyncError(msg)
    val state = if (e is VaultLockedError) "locked" else if (d.offline) "offline" else "error"
    val pending = runCatching { pendingCount(db) }.getOrDefault(status.pending)
    setStatus { copy(state = state, error = d.message, detail = if (d.offline || !BuildConfig.DEBUG) null else msg, pending = pending) }
    throw e
  }
}

/** Apply other phones' new files. Returns how many rows changed here. */
private suspend fun pull(db: Db, me: String): Int {
  val since = getSetting(db, "drive_listed_until")
  // A minute of overlap: a file written while the last list ran still shows up; re-applying is harmless.
  val files = listFiles(since?.let { Instant.parse(it).minusMillis(60_000).toString() })
  val applied = readApplied(db)
  var merged = 0

  suspend fun mergeSnapshot(device: String, file: RemoteFile?) {
    val f = file ?: findByName(snapshotName(device))
    val snap = if (f != null) readFile(f.id) else null
    if (f == null || snap == null) return
    merged += mergeIn(db, snap)
    val p = parseName(f)
    if (p?.kind == "snapshot") applied[device] = maxOf(applied[device] ?: 0, p.seq)
  }

  // On a full listing (first sync after connecting): files under our own id that this install didn't
  // write, i.e. an earlier install's (a reinstall keeps the id, db/Clock.kt). Read them like another
  // phone's and continue from their numbering, so no change file name is ever reused.
  val actions = planPull(files, me, applied).toMutableList()
  val localSeq = getSetting(db, "drive_own_seq")
  val found = if (since != null) null else ownFiles(files, me)
  val foundSeq = found?.seq
  val own = if (foundSeq != null && (localSeq == null || foundSeq > localSeq.toInt())) found else null
  if (own != null) actions.addAll(0, own.actions)

  for (a in actions) {
    if (a.type == "snapshot") {
      mergeSnapshot(a.device, a.file)
    } else {
      val seq = a.seq!!
      val last = applied[a.device]
      if (last != null && seq <= last) continue // the snapshot already had it
      val log = readFile(a.file!!.id)
      // Gone: that phone cleaned it up after a snapshot, which holds it instead.
      if (log == null) mergeSnapshot(a.device, null)
      else {
        merged += mergeIn(db, log)
        applied[a.device] = seq
      }
    }
  }

  if (own != null) {
    applied.remove(me)
    setSetting(db, "drive_own_seq", own.seq.toString())
    own.snapshot?.let { writeOwn(db, OwnSnapshot(it.file.id, it.seq)) }
  }
  writeApplied(db, applied)
  val newest = files.fold(since ?: "") { m, f -> if (f.modifiedTime > m) f.modifiedTime else m }
  if (newest.isNotEmpty()) setSetting(db, "drive_listed_until", newest)
  return merged
}

/** Upload this phone's changes since the last upload; a full snapshot now and then, then clean up. */
private suspend fun push(db: Db, me: String) {
  val mark = getSetting(db, "drive_up_clock") ?: ""
  var seq = getSetting(db, "drive_own_seq")?.toInt() ?: 0
  var own = readOwn(db)

  // 1. A change file with only the fields this phone wrote since the last upload.
  val changed = ownClockEntries(db, mark, me)
  if (changed.isNotEmpty()) {
    val tables = LinkedHashMap<String, List<Row>>()
    for (tbl in SYNCED_TABLES) {
      val cols = LinkedHashMap<String, LinkedHashSet<String>>()
      for (c in changed) if (c.tbl == tbl) cols.getOrPut(c.rowId) { LinkedHashSet() }.add(c.col)
      if (cols.isEmpty()) continue
      val ids = cols.keys.toList()
      val rows = mutableListOf<Row>()
      for (chunk in ids.chunked(500)) rows += db.all("SELECT * FROM $tbl WHERE id IN (${chunk.joinToString(",") { "?" }})", chunk)
      tables[tbl] = rows.map { r ->
        val part = linkedMapOf("id" to r["id"], "updated_at" to r["updated_at"])
        for (col in cols[r["id"].toString()] ?: emptySet()) part[col] = r[col]
        part
      }
    }
    seq += 1
    val body = Snapshot("changes", System.currentTimeMillis(), me, tables, packClocks(changed))
    upload(logName(me, seq), fileBody(db, body), null, mapOf("name" to deviceName()))
    // Saved straight away: a crash after the upload must not reuse this seq for different changes.
    setSetting(db, "drive_own_seq", seq.toString())
    setSetting(db, "drive_up_clock", changed.last().hlc)
  }

  // 2. A full snapshot: the first time, then every 50 change files.
  if (own != null && seq - own.seq < SNAPSHOT_EVERY) return
  val snap = buildSnapshot(db, me)
  // shortcut: the snapshot is the whole database (fine to a few MB, ~10k entries); it's only written every 50 change files.
  val props = mapOf("seq" to seq.toString(), "name" to deviceName())
  val body = fileBody(db, snap)
  val existing = own?.id ?: findByName(snapshotName(me))?.id
  val file = try {
    upload(snapshotName(me), body, existing, props)
  } catch (e: Exception) {
    // Removed from another phone's devices list: write it afresh.
    if (existing != null && Regex("Google Drive 404").containsMatchIn(message(e))) upload(snapshotName(me), body, null, props) else throw e
  }
  own = OwnSnapshot(file.id, seq)
  writeOwn(db, own)

  // 3. Clean up: change files the snapshot holds, except the newest few (phones that are only a little
  // behind keep reading small files instead of the whole snapshot); all of them after an encryption change.
  val keep = if (getSetting(db, "drive_purge") == "1") 0 else KEEP_LOGS
  val all = listFiles()
  for (f in all) {
    val p = parseName(f)
    if (p?.kind == "log" && p.device == me && p.seq <= seq - keep) remove(f.id)
  }
  setSetting(db, "drive_purge", null)
  // And phones gone for months (a reinstall, a sold phone) whose every change is already here.
  val applied = readApplied(db)
  for (d in staleDevices(groupDevices(all), me, applied, System.currentTimeMillis())) for (f in d.files) remove(f.id)
}

data class ListDevices(val me: String, val devices: List<DeviceInfo>)

/** Phones backing up to this Google account (this one included), most recently seen first. */
suspend fun listDevices(db: Db): ListDevices = ListDevices(deviceId(db), groupDevices(listFiles()))

/**
 * Remove a phone's files from Drive (a sold phone, an old install). Syncs first, so everything it
 * wrote is kept here and in this phone's snapshot; if that phone is still in use, it simply backs up
 * again next time.
 */
suspend fun removeDevice(db: Db, device: String) {
  syncNow(db)
  // A fresh snapshot of this phone first: its change files hold only its own edits, while the snapshot
  // holds everything merged here, so phones that never read the removed phone's files still get them.
  requestSnapshot(db)
  syncNow(db)
  val devices = listDevices(db).devices
  for (f in devices.find { it.device == device }?.files ?: emptyList()) remove(f.id)
  val applied = readApplied(db)
  applied.remove(device)
  writeApplied(db, applied)
}

/** Sign in to Google and start backing up. Existing backups (another phone, a reinstall) merge in first. */
suspend fun connectDrive(db: Db): String? {
  val email = signIn() ?: return null
  setSetting(db, "drive_account", email)
  setStatus { copy(account = email, state = "idle") }
  syncNow(db)
  return email
}

/** Stop backing up. The data stays on this phone, and the backup stays in Drive. */
suspend fun disconnectDrive(db: Db) {
  signOut()
  setSetting(db, "drive_account", null)
  SecureStore.deleteItem(KEY_STORE)
  // What was read from this account. Kept: drive_own_seq, so this phone's next change file never reuses a number.
  db.run(READ_FROM_ACCOUNT)
  setStatus { copy(state = "off", encrypted = false, account = null, error = null, detail = null) }
}
