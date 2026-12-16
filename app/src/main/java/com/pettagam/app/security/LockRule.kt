package com.pettagam.app.security

/** Lock again on return if the lock is on and the app was away at least `lockAfterSec`. */
fun shouldLock(enabled: Boolean, lockAfterSec: Int, backgroundedAt: Long?, now: Long): Boolean =
  enabled && backgroundedAt != null && now - backgroundedAt >= lockAfterSec * 1000L
