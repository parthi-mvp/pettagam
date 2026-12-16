package com.pettagam.app.onboarding

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pettagam.app.lib.Kv

/** Whether this phone has been through the welcome screens. Once per install; read before the first frame. */
object WelcomeSeen {
  private const val KEY = "welcome_done"
  var seen by mutableStateOf(Kv.getItem(KEY) == "1")
    private set
  /** "Restore from Google Drive" was tapped: Home opens Backup once the app has mounted. */
  var restore by mutableStateOf(false)

  fun markSeen(restore: Boolean = false) {
    Kv.setItem(KEY, "1")
    this.restore = restore
    seen = true
  }
}
