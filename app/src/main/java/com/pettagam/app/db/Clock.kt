package com.pettagam.app.db

import android.annotation.SuppressLint
import android.provider.Settings
import com.pettagam.app.App
import com.pettagam.app.sync.observe
import com.pettagam.app.sync.tick
import java.security.MessageDigest

/**
 * This phone's id: names its backup files and ends each of its clocks. From the Android ID (hashed), so a
 * reinstall picks up its own backup. The package name is mixed in, so this app and the Expo one on the same
 * phone (same signing key = same Android ID) never write the same backup files. Fixed once chosen.
 */
suspend fun deviceId(db: Db): String {
  getSetting(db, "device_id")?.takeIf { it.isNotEmpty() }?.let { return it }
  val id = phoneId() ?: (java.util.UUID.randomUUID().toString().take(8) + System.currentTimeMillis().toString(36))
  setSetting(db, "device_id", id)
  return id
}

@SuppressLint("HardwareIds")
private fun phoneId(): String? = runCatching {
  val raw = Settings.Secure.getString(App.ctx.contentResolver, Settings.Secure.ANDROID_ID) ?: return null
  val hash = MessageDigest.getInstance("SHA-256").digest("pettagam:${App.ctx.packageName}:$raw".toByteArray())
  "p" + hash.joinToString("") { "%02x".format(it) }.take(15)
}.getOrNull()

/** The clock for a local edit (stored, so the next one is always later). */
suspend fun nextClock(db: Db): String {
  val c = tick(getSetting(db, "hlc_last"), System.currentTimeMillis(), deviceId(db))
  setSetting(db, "hlc_last", c)
  return c
}

/** After merging other phones' edits: move this phone's clock past the newest one seen. */
suspend fun observeClock(db: Db, remote: String) {
  val last = getSetting(db, "hlc_last")
  if (last != null && last >= remote) return
  setSetting(db, "hlc_last", observe(last, remote, System.currentTimeMillis(), deviceId(db)))
}

/** Record that these columns of a row were written at `clock`. */
suspend fun stampFields(db: Db, tbl: String, rowId: String, cols: List<String>, clock: String) {
  for (col in cols) {
    db.run(
      "INSERT INTO field_clock (tbl, row_id, col, hlc) VALUES (?, ?, ?, ?) ON CONFLICT(tbl, row_id, col) DO UPDATE SET hlc = excluded.hlc",
      listOf(tbl, rowId, col, clock),
    )
  }
}
