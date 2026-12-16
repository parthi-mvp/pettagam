package com.pettagam.app.sync

import com.pettagam.app.db.Row

// Field-level CRDT for multi-device sync (unit-tested in CrdtTest).
//
// Every column of every row is its own last-writer-wins register: the value written with the highest
// clock wins. Clocks are hybrid logical clocks (wall time + counter + device), written as strings
// that sort in clock order, so "highest" is plain string comparison. Merging is commutative,
// associative and idempotent: phones that have seen the same edits hold the same data, whatever order
// the edits arrived in. Rows are db.Row maps; "id" (String) and "updated_at" (Long) are always present.

/** A sortable clock: 9 base-36 digits of ms, 4 of counter, then the device id ("lzx…-0003-ab12"). */
typealias Clock = String

private fun pad(n: Long, width: Int) = n.toString(36).padStart(width, '0')
fun clockOf(millis: Long, counter: Long, node: String): Clock = "${pad(millis, 9)}-${pad(counter, 4)}-$node"

data class ParseClock(val millis: Long, val counter: Long, val node: String)

fun parseClock(c: Clock): ParseClock {
  val parts = c.split("-")
  return ParseClock(parts[0].toLong(36), parts.getOrElse(1) { "0" }.toLong(36), parts.drop(2).joinToString("-"))
}

/** The clock for a new local edit: never behind the wall clock, never behind any clock seen before. */
fun tick(last: Clock?, wall: Long, node: String): Clock {
  val l = last?.let(::parseClock) ?: ParseClock(0, 0, "")
  val millis = maxOf(l.millis, wall)
  return clockOf(millis, if (millis == l.millis) l.counter + 1 else 0, node)
}

/** After merging another phone's clock: move past it, so later local edits beat what was just seen. */
fun observe(last: Clock?, remote: Clock, wall: Long, node: String): Clock {
  val l = last?.let(::parseClock) ?: ParseClock(0, 0, "")
  val r = parseClock(remote)
  val millis = maxOf(l.millis, r.millis, wall)
  val counter = when {
    millis == l.millis && millis == r.millis -> maxOf(l.counter, r.counter) + 1
    millis == l.millis -> l.counter + 1
    millis == r.millis -> r.counter + 1
    else -> 0
  }
  return clockOf(millis, counter, node)
}

/** Columns that aren't registers: the key, and the local "last touched" stamp (kept as the max). */
val NOT_A_FIELD = setOf("id", "updated_at")

/** A row with the clock of each of its columns. */
data class RowState(val row: Row, val clocks: Map<String, Clock>)

/**
 * A column with no clock was never written: a default category's seeded values, or a column a later
 * migration added. Any real write beats it.
 */
private fun clockFor(s: RowState, col: String) = s.clocks[col] ?: ""

private fun updatedAt(r: Row?) = (r?.get("updated_at") as? Number)?.toLong() ?: 0L

data class MergeRow(val patch: Map<String, Any?>, val clocks: Map<String, Clock>)

/**
 * Merge another phone's copy of a row into ours: each column takes the remote value only when its
 * clock is higher. Returns the changed columns (with updated_at) and their new clocks, or null.
 */
fun mergeRow(local: RowState?, remote: RowState): MergeRow? {
  val patch = LinkedHashMap<String, Any?>()
  val clocks = LinkedHashMap<String, Clock>()
  for (col in remote.row.keys) {
    if (col in NOT_A_FIELD) continue
    val rc = clockFor(remote, col)
    if (local != null && rc <= clockFor(local, col)) continue
    patch[col] = remote.row[col]
    clocks[col] = rc
  }
  if (patch.isEmpty()) return null
  patch["updated_at"] = maxOf(updatedAt(local?.row), updatedAt(remote.row))
  return MergeRow(patch, clocks)
}

/** Same value, numbers by value (a Long 5 from SQLite equals a Double 5.0 from JSON). */
private fun same(a: Any?, b: Any?): Boolean =
  if (a is Number && b is Number) a.toDouble() == b.toDouble() else if (a is Boolean || b is Boolean) num(a) == num(b) else a == b

// SQLite and the Expo app store booleans as 0/1.
private fun num(v: Any?): Any? = when (v) {
  is Boolean -> if (v) 1.0 else 0.0
  is Number -> v.toDouble()
  else -> v
}

/** Columns whose value changed from `before` to `after` (all of them for a new row). */
fun changedColumns(before: Row?, after: Row): List<String> =
  after.keys.filter { c -> c !in NOT_A_FIELD && (before == null || !same(before[c], after[c])) }

/**
 * Clocks in a backup file, compactly: per row, the most common clock as `_` plus only the columns
 * that differ (a row written once has one clock for all its columns). table → row id → col (or "_") → clock.
 */
typealias PackedClocks = Map<String, Map<String, Map<String, Clock>>>

data class ClockEntry(val tbl: String, val rowId: String, val col: String, val hlc: Clock)

fun packClocks(entries: List<ClockEntry>): PackedClocks {
  val byRow = LinkedHashMap<Pair<String, String>, LinkedHashMap<String, Clock>>()
  for (e in entries) byRow.getOrPut(e.tbl to e.rowId) { LinkedHashMap() }[e.col] = e.hlc
  val out = LinkedHashMap<String, LinkedHashMap<String, Map<String, Clock>>>()
  for ((key, cols) in byRow) {
    val counts = cols.values.groupingBy { it }.eachCount()
    val base = counts.entries.sortedWith(compareByDescending<Map.Entry<Clock, Int>> { it.value }.thenBy { it.key }).first().key
    val packed = LinkedHashMap<String, Clock>()
    packed["_"] = base
    for ((col, c) in cols) if (c != base) packed[col] = c
    out.getOrPut(key.first) { LinkedHashMap() }[key.second] = packed
  }
  return out
}

/** The clocks of one row from a backup file: the row's own entries, its base for the rest, or none. */
fun unpackRow(packed: PackedClocks?, tbl: String, row: Row): Map<String, Clock> {
  val p = packed?.get(tbl)?.get(row["id"]?.toString()) ?: return emptyMap()
  val out = LinkedHashMap<String, Clock>()
  for (col in row.keys) if (col !in NOT_A_FIELD) out[col] = p[col] ?: p.getValue("_")
  return out
}

/**
 * Only the columns this phone's table has. A phone on a newer app version may send a column added
 * after this one's version (written as "no such column" otherwise, failing every sync until it updates);
 * it's skipped here and read again from the snapshots once this phone updates (see migrate()).
 */
fun knownColumns(row: Row, columns: Set<String>): Row {
  val out = LinkedHashMap<String, Any?>()
  out["id"] = row["id"]
  out["updated_at"] = row["updated_at"]
  for ((k, v) in row) if (k in columns) out[k] = v
  return out
}
