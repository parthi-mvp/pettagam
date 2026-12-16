package com.pettagam.app.sync

// What to download from Drive and in what order.
//
// Files in the app folder, per phone ("device"):
//   pettagam-<device>.json        its full snapshot; appProperties.seq = the last change file it includes
//   log-<device>-<seq>.json       one batch of its own edits since the previous file (seq 1, 2, 3…)
// Each phone keeps, per other phone, the last seq it applied. New change files after that are applied
// in order; a gap (files deleted after a snapshot) or a phone seen for the first time means reading
// its snapshot first, then any change files after the snapshot's seq.

import java.time.Instant

data class RemoteFile(val id: String, val name: String, val modifiedTime: String, val appProperties: Map<String, String>? = null)

const val SNAPSHOT_PREFIX = "pettagam-"
const val LOG_PREFIX = "log-"

/**
 * With "Encrypt my Drive backup" on: the salt and a check value for the sync password (never the key).
 * Its name doesn't match a device file, so planning and the devices list ignore it.
 */
const val VAULT_FILE = "pettagam-vault-key.json"

/** The Drive search for Pettagam's files (all, or changed after `since`, RFC 3339). */
fun listQuery(since: String? = null) =
  "(name contains '$SNAPSHOT_PREFIX' or name contains '$LOG_PREFIX') and trashed = false" + (if (since != null) " and modifiedTime > '$since'" else "")

fun snapshotName(device: String) = "$SNAPSHOT_PREFIX$device.json"
fun logName(device: String, seq: Int) = "$LOG_PREFIX$device-${seq.toString().padStart(8, '0')}.json"

/** kind: "snapshot" | "log" */
data class Parsed(val kind: String, val device: String, val seq: Int)

private val LOG_RE = Regex("^log-([a-z0-9]+)-(\\d+)\\.json$")
private val SNAPSHOT_RE = Regex("^pettagam-([a-z0-9]+)\\.json$")

fun parseName(f: RemoteFile): Parsed? {
  LOG_RE.find(f.name)?.let { return Parsed("log", it.groupValues[1], it.groupValues[2].toInt()) }
  // Written before its first change file, a snapshot's seq is 0.
  SNAPSHOT_RE.find(f.name)?.let { return Parsed("snapshot", it.groupValues[1], f.appProperties?.get("seq")?.trim()?.toDoubleOrNull()?.toInt() ?: 0) }
  return null
}

/**
 * type "snapshot": merge a snapshot; `file` null = look it up by name (it wasn't among the recently changed files).
 * type "log": apply a change file (`file` and `seq` set).
 */
data class Action(val type: String, val device: String, val file: RemoteFile?, val seq: Int?)

data class FileSeq(val file: RemoteFile, val seq: Int)

/**
 * @param files     files changed since the last check (or all of them)
 * @param applied   per other device, the last seq applied here (absent = never seen)
 */
fun planPull(files: List<RemoteFile>, me: String, applied: Map<String, Int>): List<Action> {
  val actions = mutableListOf<Action>()
  class Entry(var snapshot: FileSeq? = null, val logs: MutableList<FileSeq> = mutableListOf())
  val devices = linkedMapOf<String, Entry>()

  for (f in files) {
    val p = parseName(f) ?: continue
    if (p.device == me) continue
    val e = devices.getOrPut(p.device) { Entry() }
    if (p.kind == "snapshot") e.snapshot = FileSeq(f, p.seq) else e.logs += FileSeq(f, p.seq)
  }

  for ((device, e) in devices) {
    val last = applied[device]
    val pending = e.logs.filter { last == null || it.seq > last }.sortedBy { it.seq }

    val firstTime = last == null
    val gap = !firstTime && pending.isNotEmpty() && pending[0].seq > last!! + 1
    var from = last ?: 0
    if (firstTime || gap) {
      // Start from the snapshot (its seq tells which change files it already holds).
      actions += Action("snapshot", device, e.snapshot?.file, e.snapshot?.seq)
      from = if (e.snapshot != null) maxOf(from, e.snapshot!!.seq) else -1 // not known yet: apply every change file after the lookup decides
    }
    for (l in pending) if (from < 0 || l.seq > from) actions += Action("log", device, l.file, l.seq)
  }
  return actions
}

data class OwnFiles(val seq: Int?, val snapshot: FileSeq?, val actions: List<Action>)

/**
 * This phone's own files already on Drive: after a reinstall (same device id, see db/Clock.kt)
 * the new install reads them back like another phone's, then carries on numbering from `seq`.
 */
fun ownFiles(files: List<RemoteFile>, me: String): OwnFiles {
  val mine = files.filter { parseName(it)?.device == me }
  var seq: Int? = null
  var snapshot: FileSeq? = null
  for (f in mine) {
    val p = parseName(f)!!
    seq = maxOf(seq ?: 0, p.seq)
    if (p.kind == "snapshot") snapshot = FileSeq(f, p.seq)
  }
  // Read in the same order as another phone's: its snapshot, then change files after it.
  return OwnFiles(seq, snapshot, planPull(mine, "", emptyMap()))
}

/** Snapshot every this many change files; then keep only the newest few change files. */
const val SNAPSHOT_EVERY = 50
const val KEEP_LOGS = 20

data class DeviceInfo(
  val device: String,
  /** The phone's model as it wrote it (appProperties.name), if any. */
  var name: String?,
  /** Its newest file's time: roughly when it last backed up. */
  var lastSeen: String,
  /** Highest change file seq it has on Drive (its snapshot's when it has none). */
  var maxSeq: Int?,
  val files: MutableList<RemoteFile>,
)

/** Every phone with files in the app folder, most recently seen first. */
fun groupDevices(files: List<RemoteFile>): List<DeviceInfo> {
  val byDevice = linkedMapOf<String, DeviceInfo>()
  for (f in files) {
    val p = parseName(f) ?: continue
    val d = byDevice.getOrPut(p.device) { DeviceInfo(p.device, null, "", null, mutableListOf()) }
    d.files += f
    if (f.modifiedTime > d.lastSeen) {
      d.lastSeen = f.modifiedTime
      d.name = f.appProperties?.get("name") ?: d.name
    } else if (d.name == null) d.name = f.appProperties?.get("name")
    d.maxSeq = maxOf(d.maxSeq ?: 0, p.seq)
  }
  return byDevice.values.sortedByDescending { it.lastSeen }
}

/** A phone not seen for this long, whose changes this phone already holds, has its files removed. */
const val STALE_DEVICE_MS = 180 * 86_400_000L

/** Phones safe to clean up automatically: long unseen, and everything they wrote is already applied here. */
fun staleDevices(devices: List<DeviceInfo>, me: String, applied: Map<String, Int>, now: Long): List<DeviceInfo> = devices.filter { d ->
  d.device != me && now - Instant.parse(d.lastSeen).toEpochMilli() > STALE_DEVICE_MS && d.maxSeq != null && (applied[d.device] ?: -1) >= d.maxSeq!!
}
