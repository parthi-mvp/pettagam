package com.pettagam.app.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pettagam.app.App
import com.pettagam.app.db.onDataChange
import com.pettagam.app.db.refreshInvestments
import com.pettagam.app.invest.refreshPrices
import com.pettagam.app.reminders.syncReminders
import com.pettagam.app.reminders.useReminderPrefs
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

private const val AFTER_EDIT_MS = 2_000L

/**
 * Work that follows the data without a screen: reschedules bill reminders on open, on return to
 * the app and shortly after any edit; brings investment values and prices up to date on open and
 * return. (A tapped reminder opens its screen through MainActivity's "url" extra.)
 */
@Composable
fun BackgroundTasks() {
  val lifecycle = LocalLifecycleOwner.current.lifecycle

  DisposableEffect(lifecycle) {
    val db = App.db
    val run = { App.scope.launch { runCatching { syncReminders(db) } } }
    // On open and return only (not after edits, which revalue their own investment): interest
    // estimates move on by the day, fund NAVs and coin prices by the hour.
    val revalue = {
      App.scope.launch {
        runCatching {
          refreshInvestments(db)
          refreshPrices(db)
        }
      }
    }
    var debounce: Job? = null
    // ON_START also arrives as soon as this is added to a started screen: that's the "on open" run.
    val observer = LifecycleEventObserver { _, e ->
      if (e == Lifecycle.Event.ON_START) {
        run()
        revalue()
      }
    }
    lifecycle.addObserver(observer)
    val unsubscribe = onDataChange {
      App.scope.launch {
        debounce?.cancel()
        debounce = App.scope.launch {
          delay(AFTER_EDIT_MS)
          run()
        }
      }
    }
    onDispose {
      lifecycle.removeObserver(observer)
      unsubscribe()
      debounce?.cancel()
    }
  }

  // Reminder settings changed: reschedule straight away.
  LaunchedEffect(Unit) {
    snapshotFlow { useReminderPrefs.getState() }.drop(1).collect { App.scope.launch { runCatching { syncReminders(App.db) } } }
  }
}
