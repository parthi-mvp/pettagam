package com.pettagam.app.sync

import com.pettagam.app.db.Row
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CrdtTest {
  @Test fun clocksSortInTimeOrderAndNeverGoBackwards() {
    assertTrue(clockOf(1000, 0, "b") < clockOf(1001, 0, "a"))
    assertTrue("counter compared as a number", clockOf(1000, 2, "a") < clockOf(1000, 10, "a"))
    val a = tick(null, 5000, "p1")
    val b = tick(a, 4000, "p1") // the wall clock went back: still after a
    assertTrue(b > a)
    // A phone with a fast clock: after seeing its edit, a local edit still comes after it.
    val fast = clockOf(9_000_000, 3, "p2")
    val seen = observe(b, fast, 5000, "p1")
    assertTrue(tick(seen, 5001, "p1") > fast)
  }

  @Test fun mergeRowEachFieldKeepsItsOwnLatestEdit() {
    val base: Row = mapOf("id" to "t1", "updated_at" to 100L, "amount" to 500, "category_id" to "food", "note" to null)
    val c0 = clockOf(100, 0, "a")
    val local = RowState(base + ("category_id" to "travel"), mapOf("amount" to c0, "category_id" to clockOf(200, 0, "a"), "note" to c0))
    val remote = RowState(base + ("amount" to 650), mapOf("amount" to clockOf(150, 0, "b"), "category_id" to c0, "note" to c0))
    val m = mergeRow(local, remote)
    assertEquals("remote amount wins, local category stays", mapOf<String, Any?>("amount" to 650, "updated_at" to 100L), m?.patch)
    assertEquals("travel", mergeRow(remote, local)?.patch?.get("category_id"))
    assertNull("merging the same thing changes nothing", mergeRow(local, local))
  }

  @Test fun changedColumnsOnlyWhatReallyChanged() {
    assertEquals(emptyList<String>(), changedColumns(mapOf("id" to "x", "amount" to 5, "note" to null), mapOf("id" to "x", "amount" to 5, "note" to null, "updated_at" to 9)))
    assertEquals(listOf("amount"), changedColumns(mapOf("amount" to 5, "note" to "a"), mapOf("amount" to 6, "note" to "a")))
    assertEquals(listOf("amount"), changedColumns(null, mapOf("id" to "x", "amount" to 5, "updated_at" to 1)))
    // SQLite gives a Long where the row class holds a Double: same value, no change.
    assertEquals(emptyList<String>(), changedColumns(mapOf("amount" to 5L), mapOf("amount" to 5.0)))
  }

  @Test fun packClocksUnpackRowRoundTripWithOneBaseClockPerRow() {
    val a = clockOf(1, 0, "a")
    val b = clockOf(2, 0, "b")
    val packed = packClocks(
      listOf(
        ClockEntry("transactions", "t1", "amount", a),
        ClockEntry("transactions", "t1", "note", a),
        ClockEntry("transactions", "t1", "category_id", b),
      ),
    )
    assertEquals(mapOf("transactions" to mapOf("t1" to mapOf("_" to a, "category_id" to b))), packed)
    val row: Row = mapOf("id" to "t1", "updated_at" to 2L, "amount" to 1, "note" to null, "category_id" to "c")
    assertEquals(mapOf("amount" to a, "note" to a, "category_id" to b), unpackRow(packed, "transactions", row))
    assertEquals(emptyMap<String, Clock>(), unpackRow(packed, "accounts", row))
  }

  // ---- Convergence: simulated phones edit at random and exchange copies in random orders. ----

  private class Replica(val node: String, var last: Clock?, val rows: LinkedHashMap<String, RowState>, var wall: Long)
  private val COLS = listOf("amount", "category_id", "note", "deleted")

  /** The JS test's generator, double arithmetic and int32 wrap included, so each seed replays the same run. */
  private fun rng(seed0: Int): () -> Double {
    var seed = seed0
    return {
      val x = seed.toDouble() * 1103515245.0 + 12345.0
      seed = ((x % 4294967296.0).toLong().toInt()) and 0x7fffffff
      seed.toDouble() / 0x7fffffff
    }
  }

  /** Every write ever made: the expected final value of each field is the one with the highest clock. */
  private fun edit(r: Replica, rand: () -> Double, oracle: MutableMap<String, Pair<Clock, Any?>>) {
    r.wall += Math.floor(rand() * 50).toLong() - 10 // clocks drift and even step back
    val id = "t${Math.floor(rand() * 4).toInt()}"
    val cur = r.rows[id]
    val clock = tick(r.last, r.wall, r.node)
    r.last = clock
    val next = LinkedHashMap<String, Any?>(cur?.row ?: mapOf("id" to id, "updated_at" to r.wall, "amount" to 0, "category_id" to null, "note" to null, "deleted" to 0))
    val cols = if (cur != null) listOf(COLS[Math.floor(rand() * COLS.size).toInt()]) else COLS
    for (c in cols) next[c] = if (c == "deleted") (if (rand() < 0.5) 1 else 0) else "${r.node}-${Math.floor(rand() * 100).toInt()}"
    next["updated_at"] = maxOf((cur?.row?.get("updated_at") as? Long) ?: 0L, r.wall)
    val clocks = LinkedHashMap(cur?.clocks ?: emptyMap())
    for (c in cols) {
      clocks[c] = clock
      val k = "$id|$c"
      val prev = oracle[k]
      if (prev == null || clock > prev.first) oracle[k] = clock to next[c]
    }
    r.rows[id] = RowState(next, clocks)
  }

  private fun pull(into: Replica, from: Replica) {
    for (remote in from.rows.values.toList()) {
      val id = remote.row["id"] as String
      val local = into.rows[id]
      val m = mergeRow(local, remote) ?: continue
      for (c in m.clocks.values) into.last = observe(into.last, c, into.wall, into.node)
      into.rows[id] = RowState((local?.row ?: remote.row) + m.patch, (local?.clocks ?: emptyMap()) + m.clocks)
    }
  }

  private fun fields(r: Replica) = r.rows.values.sortedBy { it.row["id"] as String }.map { s -> COLS.map { s.row[it] } }

  @Test fun convergenceThreePhonesRandomEditsRandomSyncOrderSameDataAtTheEnd() {
    for (seed in 1..200) {
      val rand = rng(seed)
      val phones = listOf("a", "b", "c").mapIndexed { i, node -> Replica(node, null, LinkedHashMap(), 1000L + i * 37) }
      val oracle = HashMap<String, Pair<Clock, Any?>>()
      repeat(60) {
        val p = phones[Math.floor(rand() * 3).toInt()]
        if (rand() < 0.6) edit(p, rand, oracle)
        else pull(p, phones[Math.floor(rand() * 3).toInt()])
      }
      // Everyone pulls from everyone (twice, so changes relay through a third phone too).
      repeat(2) { for (p in phones) for (q in phones) if (p !== q) pull(p, q) }
      assertEquals("seed $seed", fields(phones[0]), fields(phones[1]))
      assertEquals("seed $seed", fields(phones[1]), fields(phones[2]))
      // And the agreed data is right: every field holds its latest write, not just the same thing everywhere.
      for ((k, v) in oracle) {
        val (id, col) = k.split("|")
        assertEquals("seed $seed: $k", v.second, phones[0].rows[id]?.row?.get(col))
      }
    }
  }

  @Test fun knownColumnsANewerPhonesExtraColumnsAreLeftOutTheRestMergesAsUsual() {
    val newer: Row = mapOf("id" to "a1", "updated_at" to 5L, "name" to "HDFC", "remind_days" to 3)
    val cols = setOf("id", "updated_at", "name")
    assertEquals(mapOf("id" to "a1", "updated_at" to 5L, "name" to "HDFC"), knownColumns(newer, cols))
    val m = mergeRow(null, RowState(knownColumns(newer, cols), mapOf("name" to clockOf(5, 0, "b"), "remind_days" to clockOf(5, 0, "b"))))
    assertEquals(listOf("name", "updated_at"), (m?.patch?.keys ?: emptySet()).sorted())
  }

  @Test fun aFieldNeverWrittenHereTakesAnyRealWrite() {
    val local = RowState(mapOf("id" to "a1", "updated_at" to 900L, "name" to "HDFC", "remind_days" to null), mapOf("name" to clockOf(900, 0, "me")))
    val remote = RowState(
      mapOf("id" to "a1", "updated_at" to 500L, "name" to "HDFC", "remind_days" to 3),
      mapOf("name" to clockOf(100, 0, "b"), "remind_days" to clockOf(500, 0, "b")),
    )
    assertEquals(mapOf<String, Any?>("remind_days" to 3, "updated_at" to 900L), mergeRow(local, remote)?.patch)
    val seed = RowState(mapOf("id" to "cat-food", "updated_at" to 0L, "color" to "#f00"), emptyMap())
    assertNull("two untouched seeds: nothing to merge", mergeRow(seed, seed))
  }
}
