package com.pettagam.app.sync

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

@Composable
fun useSyncStatus(): SyncStatus {
  var s by remember { mutableStateOf(getSyncStatus()) }
  DisposableEffect(Unit) {
    val off = onSyncStatus { s = it }
    s = getSyncStatus()
    onDispose { off() }
  }
  return s
}
