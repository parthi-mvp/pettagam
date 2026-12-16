package com.pettagam.app.sync

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Byte compatibility with the Expo app: vectors made by its src/sync/vault.ts (@noble scrypt + AES-GCM). */
class VaultTest {
  private val fromExpo = """{"app":"pettagam-backup","v":1,"kdf":{"name":"scrypt","N":16384,"r":8,"p":1,"salt":"jxhusvJ9JuFLq5EN/GxloQ=="},"iv":"pDXZCwgwjRkpXYyY","data":"+ot/i3Znansuyb/z5VApiZ09ZNsTEohmeIJmf97TJj0AC9R2yxlDmvWIwHht9dc645ONKIAdvxeSAWvJ9w=="}"""

  @Test fun opensAFileTheExpoAppSaved() = runBlocking {
    val o = JSONObject(fromExpo)
    assertTrue(isSealed(o))
    assertEquals("""{"kind":"snapshot","x":"₹ தமிழ்"}""", open(sealedOf(o), "pässword-1"))
  }

  @Test fun derivesTheSameKey() = runBlocking {
    assertEquals("hBIANZUxcOiGfNcIIH/4NF6krUcRSYAa9mHhXj0pqvE=", toBase64(deriveKey("pässword-1", ByteArray(16))))
  }

  @Test(expected = WrongPasswordError::class)
  fun wrongPassword(): Unit = runBlocking { open(sealedOf(JSONObject(fromExpo)), "nope"); Unit }

  @Test fun roundTrip() = runBlocking {
    val s = seal("hello", "pw", randomBytes)
    assertEquals("hello", open(sealedOf(JSONObject(s.toJson().toString())), "pw"))
  }
}
