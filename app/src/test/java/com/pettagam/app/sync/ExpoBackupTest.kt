package com.pettagam.app.sync

import com.pettagam.app.db.Row
import com.pettagam.app.db.balanceOf
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A backup file saved by the Expo app ("Save a backup file", invented data, password test-password-123)
 * must restore here, and a file sealed here must use the same format. resources/expo-backup.expected.json
 * holds what the Expo side counted. Kotlin → Expo: this test writes build/kotlin-backup.json; decrypt it
 * with the Expo code via the fixture script (`make-backup.mjs --open <path>`).
 */
class ExpoBackupTest {
  private val password = "test-password-123"
  private fun resource(name: String) = javaClass.getResource("/$name")!!.readText()
  private val expected = JSONObject(resource("expo-backup.expected.json"))
  private val fileJson = JSONObject(resource("expo-backup.json"))

  private fun isLive(r: Row) = (r["deleted"] as? Number)?.toInt() != 1

  private fun checkSnapshot(snap: Snapshot) {
    assertEquals("snapshot", snap.kind)
    assertEquals(expected.getString("deviceId"), snap.deviceId)
    val tables = expected.getJSONObject("tables")
    for (t in tables.keys()) {
      val rows = snap.tables[t] ?: emptyList()
      assertEquals("$t rows", tables.getJSONObject(t).getInt("rows"), rows.size)
      assertEquals("$t live rows", tables.getJSONObject(t).getInt("live"), rows.count(::isLive))
    }
    val c = expected.getJSONObject("counts")
    assertEquals(SnapshotCounts(c.getInt("transactions"), c.getInt("accounts"), c.getInt("investments"), c.getInt("budgets")), snapshotCounts(snap))

    val samples = expected.getJSONArray("samples")
    for (i in 0 until samples.length()) {
      val s = samples.getJSONObject(i)
      val table = s.getString("table")
      val id = s.getString("id")
      val row = snap.tables[table]?.find { it["id"] == id }
      assertNotNull("$table/$id (${s.getString("why")})", row)
      val want = s.getJSONObject("row")
      assertEquals("$table/$id columns", want.keys().asSequence().toSet(), row!!.keys)
      for (col in want.keys().asSequence().toSet()) {
        val w = want.get(col)
        val got = row[col]
        when (w) {
          JSONObject.NULL -> assertNull("$table/$id.$col", got)
          is Number -> assertEquals("$table/$id.$col", w.toDouble(), (got as Number).toDouble(), 1e-9)
          else -> assertEquals("$table/$id.$col", w, got)
        }
      }
      if (s.isNull("clocks")) {
        assertNull("$table/$id has no clocks", snap.clocks[table]?.get(id))
      } else {
        val wantClocks = s.getJSONObject("clocks").let { o -> o.keys().asSequence().toSet().associateWith { o.getString(it) } }
        assertEquals("$table/$id clocks", wantClocks, unpackRow(snap.clocks, table, row))
        val packed = s.getJSONObject("packed").let { o -> o.keys().asSequence().toSet().associateWith { o.getString(it) } }
        assertEquals("$table/$id packed clocks", packed, snap.clocks[table]?.get(id))
      }
    }

    // Balances by the accountBalances rule, from the restored rows.
    val txns = (snap.tables["transactions"] ?: emptyList()).filter(::isLive)
    val balances = expected.getJSONObject("balances")
    for (a in (snap.tables["accounts"] ?: emptyList()).filter(::isLive)) {
      val id = a["id"] as String
      var flow = 0.0
      for (t in txns) {
        val amount = (t["amount"] as Number).toDouble()
        when {
          t["account_id"] == id -> flow += if (t["type"] == "income") amount else -amount
          t["to_account_id"] == id && t["type"] == "transfer" -> flow += amount
        }
      }
      val balance = balanceOf(a["type"] as String, (a["opening_balance"] as Number).toDouble(), flow)
      assertEquals("balance of ${a["name"]}", balances.getDouble(id), balance, 0.01)
    }
  }

  @Test fun expoBackupFileDecryptsAndRestoresEveryRow() = runBlocking {
    assertTrue(isSealed(fileJson))
    val f = expected.getJSONObject("file")
    val sealed = sealedOf(fileJson)
    assertEquals(f.getJSONObject("kdf").getInt("N"), sealed.kdf.N)
    checkSnapshot(unlockBackupFile(sealed, password))
  }

  @Test fun restoreReportsEveryRowOnceUpToTheTotal() = runBlocking {
    val snap = unlockBackupFile(sealedOf(fileJson), password)
    val db = com.pettagam.app.db.Db.open(":memory:")
    com.pettagam.app.db.migrate(db)
    val seen = mutableListOf<Pair<Int, Int>>()
    mergeIn(db, snap) { done, total -> seen += done to total }
    val total = com.pettagam.app.db.SYNCED_TABLES.sumOf { snap.tables[it]?.size ?: 0 }
    assertTrue(total > 0)
    assertEquals((1..total).map { it to total }, seen)
    // Restoring twice changes nothing.
    assertEquals(0, mergeIn(db, snap))
  }

  @Test fun wrongPasswordIsRefused() {
    assertThrows(WrongPasswordError::class.java) { runBlocking { open(sealedOf(fileJson), "test-password-124") } }
  }

  @Test fun kotlinSealedFileHasTheExpoFormatAndRoundTrips() = runBlocking {
    val snap = unlockBackupFile(sealedOf(fileJson), password)
    val text = snap.toJson().toString()
    val out = seal(text, password, randomBytes).toJson().toString()

    // The file as the Expo restore screen reads it: { app, v, kdf: { name, N, r, p, salt }, iv, data }.
    val o = JSONObject(out)
    val f = expected.getJSONObject("file")
    assertEquals(setOf("app", "v", "kdf", "iv", "data"), o.keys().asSequence().toSet())
    assertEquals(f.getString("app"), o.getString("app"))
    assertEquals(f.getInt("v"), o.getInt("v"))
    val kdf = o.getJSONObject("kdf")
    assertEquals(setOf("name", "N", "r", "p", "salt"), kdf.keys().asSequence().toSet())
    for (k in listOf("name", "N", "r", "p")) assertEquals(k, f.getJSONObject("kdf").get(k).toString(), kdf.get(k).toString())
    assertEquals(f.getInt("saltBytes"), fromBase64(kdf.getString("salt")).size)
    assertEquals(f.getInt("ivBytes"), fromBase64(o.getString("iv")).size)
    assertEquals(text.toByteArray(Charsets.UTF_8).size + f.getInt("tagBytes"), fromBase64(o.getString("data")).size)
    assertTrue(isSealed(o))
    assertTrue(!out.contains("Acme Technologies"))

    // Same text back, and the same data as the Expo file.
    assertEquals(text, open(sealedOf(o), password))
    checkSnapshot(unlockBackupFile(sealedOf(o), password))

    // For the Kotlin → Expo check: make-backup.mjs --open <this file>.
    val file = File("build/kotlin-backup.json")
    file.parentFile?.mkdirs()
    file.writeText(out)
    println("Kotlin-sealed backup: ${file.absolutePath}")
  }

  @Test fun base64AndKeySealedMatchTheExpoHelpers() = runBlocking {
    val bytes = randomBytes(200_000)
    assertArrayEquals(bytes, fromBase64(toBase64(bytes)))
    val key = deriveKey("sync pw", randomBytes(16))
    val box = sealWithKey("Swiggy ₹ தமிழ்", key, randomBytes)
    assertTrue(isKeySealed(box.toJson()) && !isSealed(box.toJson()))
    assertEquals("Swiggy ₹ தமிழ்", openWithKey(keySealedOf(box.toJson()), key))
  }
}
