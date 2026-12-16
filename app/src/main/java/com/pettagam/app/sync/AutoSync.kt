package com.pettagam.app.sync

import android.net.ConnectivityManager
import android.net.Network
import androidx.activity.compose.LocalActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pettagam.app.App
import com.pettagam.app.db.onDataChange
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

/**
 * The running activity, for what needs one from a suspend function: Google consent, the share sheet,
 * the file picker, the permission prompt, BiometricPrompt. Set by AutoSync (always on screen).
 */
object ActivityHost {
  private var ref: WeakReference<FragmentActivity>? = null
  private val keys = AtomicInteger()
  val activity: FragmentActivity? get() = ref?.get()

  fun attach(a: FragmentActivity?) { ref = a?.let { WeakReference(it) } }

  /** startActivityForResult as a suspend call. */
  suspend fun <I, O> launch(contract: ActivityResultContract<I, O>, input: I): O = withContext(Dispatchers.Main) {
    val a = activity ?: throw IllegalStateException("No activity to start from")
    suspendCancellableCoroutine { cont ->
      lateinit var launcher: ActivityResultLauncher<I>
      launcher = a.activityResultRegistry.register("pettagam-result-${keys.incrementAndGet()}", contract) { r ->
        launcher.unregister()
        if (cont.isActive) cont.resume(r)
      }
      cont.invokeOnCancellation { launcher.unregister() }
      launcher.launch(input)
    }
  }
}

// Uploads carry only what changed, so a short pause just batches a burst of edits.
private const val AFTER_EDIT_MS = 5_000L
// While open: look for other phones' changes now and then (a cheap file list when nothing changed).
private const val WHILE_OPEN_MS = 10 * 60_000L

/**
 * Keeps this phone and its Google Drive backup in step (a no-op until Drive is connected):
 * on open, on return to foreground, on leaving the app, a few seconds after any edit,
 * every 10 minutes while open, and as soon as the internet comes back.
 * Offline failures are quiet; field clocks keep track of what still needs uploading.
 */
@Composable
fun AutoSync() {
  val activity = LocalActivity.current as? FragmentActivity
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  DisposableEffect(activity) {
    ActivityHost.attach(activity)
    onDispose { if (ActivityHost.activity === activity) ActivityHost.attach(null) }
  }

  DisposableEffect(lifecycle) {
    val db = App.db
    val run = { App.scope.launch { runCatching { syncNow(db) } } }
    var debounce: Job? = null

    App.scope.launch { runCatching { refreshPending(db) } }
    run()
    // Leaving the app or coming back to it.
    val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_START || e == Lifecycle.Event.ON_STOP) run() }
    lifecycle.addObserver(observer)
    val unsubscribe = onDataChange { table ->
      if (table != "*") App.scope.launch { // '*' is emitted by sync itself
        runCatching { refreshPending(db) }
        debounce?.cancel()
        debounce = App.scope.launch {
          delay(AFTER_EDIT_MS)
          run()
        }
      }
    }
    // Back online → upload what was queued while offline.
    val cm = App.ctx.getSystemService(ConnectivityManager::class.java)
    var wasOnline: Boolean? = cm.activeNetwork != null
    val net = object : ConnectivityManager.NetworkCallback() {
      override fun onAvailable(network: Network) {
        if (wasOnline == false) run()
        wasOnline = true
      }
      override fun onLost(network: Network) { wasOnline = false }
    }
    runCatching { cm.registerDefaultNetworkCallback(net) }

    onDispose {
      lifecycle.removeObserver(observer)
      unsubscribe()
      debounce?.cancel()
      runCatching { cm.unregisterNetworkCallback(net) }
    }
  }

  LaunchedEffect(lifecycle) {
    while (true) {
      delay(WHILE_OPEN_MS)
      if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) runCatching { syncNow(App.db) }
    }
  }
}
