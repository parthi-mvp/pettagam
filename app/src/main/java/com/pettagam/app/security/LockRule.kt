package com.pettagam.app.security

/** How long the camera, a picker or the PIN screen may take before it counts as having left the app. */
const val PICKER_MS = 5 * 60_000L

/** Lock again on return if the lock is on and the app was away at least `lockAfterSec`. */
fun shouldLock(enabled: Boolean, lockAfterSec: Int, backgroundedAt: Long?, now: Long): Boolean =
  enabled && backgroundedAt != null && now - backgroundedAt >= lockAfterSec * 1000L
