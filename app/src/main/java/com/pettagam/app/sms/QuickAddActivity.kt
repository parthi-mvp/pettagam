package com.pettagam.app.sms

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.app.NotificationManagerCompat
import com.pettagam.app.App
import com.pettagam.app.quickadd.QuickAddCard
import com.pettagam.app.theme.PettagamTheme
import com.pettagam.app.ui.AppToaster
import com.pettagam.app.ui.DialogHost
import java.lang.ref.WeakReference

/**
 * See-through screen with the quick-add card (quickadd/QuickAdd.kt) over whatever app is open.
 * Its own task (manifest), so closing it returns to that app. Saves through the same database.
 */
class QuickAddActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(null)
    enableEdgeToEdge()
    // Back closes the card (never just moves its task behind, which would leave isShowing stuck true).
    onBackPressedDispatcher.addCallback(this) { finish() }
    current = WeakReference(this)
    val n = intent.getIntExtra(SmsPopup.EXTRA_NOTIFICATION, 0)
    if (n != 0) NotificationManagerCompat.from(this).cancel(n)
    val address = intent.getStringExtra(SmsPopup.EXTRA_ADDRESS) ?: ""
    val body = intent.getStringExtra(SmsPopup.EXTRA_BODY) ?: ""
    val date = intent.getDoubleExtra(SmsPopup.EXTRA_DATE, System.currentTimeMillis().toDouble()).toLong()
    setContent {
      var ready by remember { mutableStateOf(false) }
      LaunchedEffect(Unit) {
        // A receiver can start this with the app process cold: wait for the schema.
        runCatching { App.dbReady.await() }.onSuccess { ready = true }.onFailure { finish() }
      }
      PettagamTheme {
        Box(Modifier.fillMaxSize()) {
          if (ready) QuickAddCard(address, body, date)
          AppToaster()
          DialogHost()
        }
      }
    }
  }

  override fun onDestroy() {
    if (current?.get() === this) current = null
    super.onDestroy()
  }

  companion object {
    private var current: WeakReference<QuickAddActivity>? = null
    val isShowing get() = current?.get()?.isFinishing == false
    fun close() {
      current?.get()?.let { it.runOnUiThread { it.finish() } }
    }
  }
}
