package com.pettagam.app.sync

import com.pettagam.app.db.Db
import com.pettagam.app.db.Row
import com.pettagam.app.db.SYNCED_TABLES
import com.pettagam.app.db.observeClock
import com.pettagam.app.db.stampFields
import com.pettagam.app.db.str
import com.pettagam.app.db.upsertRaw
import org.json.JSONArray
import org.json.JSONObject

/**
 * This phone's data as one object: a snapshot (every row, soft-deleted ones included) or a change
 * file (only changed fields of changed rows), each with its columns' clocks. Drive sync and backup
 * files both use it, and both restore through mergeIn. kind: "snapshot" | "changes".
 * On disk it's the same JSON as the Expo app's.
 */
data class Snapshot(val kind: String, val exportedAt: Long, val deviceId: String, val tables: Map<String, List<Row>>, val clocks: PackedClocks) {
  fun toJson(): JSONObject = JSONObject()
    .put("kind", kind).put("exportedAt", exportedAt).put("deviceId", deviceId)
    .put("tables", JSONObject().also { t -> for ((name, rows) in tables) t.put(name, JSONArray(rows.map { rowJson(it) })) })
    .put("clocks", JSONObject().also { c ->
      for ((tbl, rows) in clocks) c.put(tbl, JSONObject().also { r -> for ((id, cols) in rows) r.put(id, JSONObject(cols)) })
    })
}

// JSONObject.put(k, null) drops the key; a column that is null must still be sent (it may have won).
private fun rowJson(r: Row) = JSONObject().also { o -> for ((k, v) in r) o.put(k, v ?: JSONObject.NULL) }

/** A JSON value as the database gives it: whole numbers Long, others Double, text String, null. */
private fun value(v: Any?): Any? = when (v) {
  null, JSONObject.NULL -> null
  is Int -> v.toLong()
  is Long -> v
  is Number -> v.toDouble().let { d -> if (d % 1.0 == 0.0 && kotlin.math.abs(d) < 9e15) d.toLong() else d }
  else -> v
}

private fun JSONObject.toMap(): Map<String, Any?> = keys().asSequence().associateWith { value(opt(it)) }

fun snapshotOf(o: JSONObject): Snapshot {
  val t = o.optJSONObject("tables") ?: JSONObject()
  val tables = t.keys().asSequence().associateWith { name ->
    val a = t.optJSONArray(name) ?: JSONArray()
    (0 until a.length()).mapNotNull { a.optJSONObject(it)?.toMap() }
  }
  val c = o.optJSONObject("clocks") ?: JSONObject()
  val clocks = c.keys().asSequence().associateWith { tbl ->
    val rows = c.getJSONObject(tbl)
    rows.keys().asSequence().associateWith { id -> rows.getJSONObject(id).let { cols -> cols.keys().asSequence().associateWith { cols.getString(it) } } }
  }
  return Snapshot(o.optString("kind"), (o.opt("exportedAt") as? Number)?.toLong() ?: 0L, o.optString("deviceId"), tables, clocks)
}

private suspend fun clockEntries(db: Db, sql: String, params: List<Any?> = emptyList()) =
  db.all(sql, params).map { ClockEntry(it.str("tbl")!!, it.str("row_id")!!, it.str("col")!!, it.str("hlc")!!) }

suspend fun buildSnapshot(db: Db, device: String): Snapshot {
  val tables = SYNCED_TABLES.associateWith { db.all("SELECT * FROM $it") }
  val clocks = packClocks(clockEntries(db, "SELECT tbl, row_id, col, hlc FROM field_clock"))
  return Snapshot("snapshot", System.currentTimeMillis(), device, tables, clocks)
}

/** The rows of field_clock newer than `mark` written by `me`, oldest first (Drive change files). */
internal suspend fun ownClockEntries(db: Db, mark: String, me: String) =
  clockEntries(db, "SELECT tbl, row_id, col, hlc FROM field_clock WHERE hlc > ? AND hlc LIKE ? ORDER BY hlc", listOf(mark, "%-$me"))

fun isSnapshot(x: Any?): Boolean = x is JSONObject && (x.opt("kind") == "snapshot" || x.opt("kind") == "changes") && x.opt("tables") is JSONObject

data class SnapshotCounts(val transactions: Int, val accounts: Int, val investments: Int, val budgets: Int)

/** How much a snapshot holds (live rows), for "1,240 entries · 12 accounts" before a restore. */
fun snapshotCounts(s: Snapshot): SnapshotCounts {
  fun live(t: String) = (s.tables[t] ?: emptyList()).count { r -> r["deleted"].let { it == null || (it as? Number)?.toDouble() == 0.0 } }
  return SnapshotCounts(live("transactions"), live("accounts"), live("investments"), live("budgets"))
}

/**
 * Merge a snapshot or change file in, field by field (newest clock wins). Returns how many rows changed here.
 * `onRow(done, total)`: rows looked at so far, for a progress bar; called off the main thread.
 */
suspend fun mergeIn(db: Db, snap: Snapshot, onRow: (Int, Int) -> Unit = { _, _ -> }): Int {
  var changed = 0
  var seen = 0
  val total = SYNCED_TABLES.sumOf { snap.tables[it]?.size ?: 0 }
  var newest: String? = null
  db.transaction { txn ->
    for (table in SYNCED_TABLES) {
      val remoteRows = snap.tables[table]
      if (remoteRows.isNullOrEmpty()) continue
      val localRows = txn.all("SELECT * FROM $table").associateBy { it.str("id")!! }
      val columns = txn.all("PRAGMA table_info($table)").map { it.str("name")!! }.toSet()
      val localClocks = HashMap<String, HashMap<String, String>>()
      for (c in txn.all("SELECT row_id, col, hlc FROM field_clock WHERE tbl = ?", listOf(table))) {
        localClocks.getOrPut(c.str("row_id")!!) { HashMap() }[c.str("col")!!] = c.str("hlc")!!
      }
      for (sent in remoteRows) {
        onRow(++seen, total)
        val remote = knownColumns(sent, columns)
        val id = remote["id"]?.toString() ?: continue
        val local = localRows[id]
        // A change file edits an entry this phone has never had whole (its snapshot normally brings it): skip.
        if (local == null && "created_at" !in remote) continue
        val m = mergeRow(local?.let { RowState(it, localClocks[id] ?: emptyMap()) }, RowState(remote, unpackRow(snap.clocks, table, remote))) ?: continue
        // A new row goes in whole; an existing one gets only the columns that won.
        upsertRaw(txn, table, if (local != null) local + m.patch else remote + m.patch)
        for ((col, c) in m.clocks) {
          stampFields(txn, table, id, listOf(col), c)
          if (newest == null || c > newest!!) newest = c
        }
        changed++
      }
    }
    // In the same transaction as the edits' clocks (nextClock runs in one too): racing a save, a separate
    // read-then-write could move hlc_last back and hand out a clock already uploaded (never sent again).
    newest?.let { observeClock(txn, it) }
  }
  return changed
}
