package com.pettagam.app.components

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pettagam.app.nav.router
import com.pettagam.app.nav.setStatusIcons
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Variant
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val OFFLINE_AFTER_MS = 1500L // a brief signal drop doesn't flash the bar
private const val BACK_ONLINE_MS = 2000L

/** Online / offline (after a short grace period) / back online (for a moment). "online" | "offline" | "back". */
@Composable
private fun useConnection(): String {
  val ctx = LocalContext.current
  var state by remember { mutableStateOf("online") }
  DisposableEffect(Unit) {
    val cm = ctx.getSystemService(ConnectivityManager::class.java)
    val main = Handler(Looper.getMainLooper())
    var shown = "online"
    val show = { s: String -> shown = s; state = s }
    val goOffline = Runnable { show("offline") }
    val goOnline = Runnable { show("online") }
    fun update(online: Boolean) {
      main.removeCallbacks(goOffline)
      if (!online) {
        main.removeCallbacks(goOnline)
        if (shown != "offline") main.postDelayed(goOffline, OFFLINE_AFTER_MS)
      } else if (shown == "offline") {
        show("back")
        main.postDelayed(goOnline, BACK_ONLINE_MS)
      }
    }
    fun reachable(c: NetworkCapabilities?) = c != null && c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) && c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    val cb = object : ConnectivityManager.NetworkCallback() {
      override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = update(reachable(caps))
      override fun onLost(network: Network) = update(false)
    }
    // No default network at start: the callback says nothing, so check once.
    if (cm.activeNetwork == null) update(false)
    cm.registerDefaultNetworkCallback(cb, main)
    onDispose {
      cm.unregisterNetworkCallback(cb)
      main.removeCallbacks(goOffline)
      main.removeCallbacks(goOnline)
    }
  }
  return state
}

/**
 * Wraps the app's screens. While offline, an amber bar sits behind the status bar and pushes every
 * screen down ("Offline · changes are saved on this phone"); when the connection returns it turns
 * green ("Back online · syncing") for a moment, then goes and the screens move back up. The screens
 * below get no top inset while it shows, so nothing is padded twice or covered.
 */
@Composable
fun OfflineFrame(content: @Composable () -> Unit) {
  val state = useConnection()
  val visible = state != "online"
  val offline = state == "offline"
  val c = theme
  val ink = if (offline) c.warningFg else c.successFg
  val activity = LocalActivity.current

  // The bar owns the status bar while it shows: icons readable on its soft tint. Screens set their own
  // style on mount, so this runs again after every navigation.
  LaunchedEffect(visible, c.dark) {
    val a = activity ?: return@LaunchedEffect
    if (!visible) return@LaunchedEffect
    val apply = suspend {
      delay(100) // shortcut: after the new screen's own effect has run; a frame-exact hook would need Nav.kt
      setStatusIcons(a, light = c.dark)
    }
    setStatusIcons(a, light = c.dark)
    launch { snapshotFlow { router.tab }.collect { apply() } }
    router.nav?.currentBackStackEntryFlow?.collect { apply() }
  }

  Column(Modifier.fillMaxSize()) {
    AnimatedVisibility(visible, enter = fadeIn(tween(200)), exit = ExitTransition.None) {
      Box(Modifier.fillMaxWidth().background(if (offline) c.warningSoft else c.successSoft).windowInsetsPadding(WindowInsets.statusBars).semantics { liveRegion = LiveRegionMode.Polite }) {
        Row(Modifier.fillMaxWidth().height(32.dp).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
          Icon(if (offline) "ms:cloud_off" else "ms:cloud_done", 16, ink)
          Text(if (offline) "Offline" else "Back online", variant = Variant.Small, weight = 500, color = ink)
          Text(if (offline) "Changes are saved on this phone" else "Syncing", variant = Variant.Small, color = ink, maxLines = 1)
        }
      }
    }
    Box(Modifier.weight(1f).fillMaxWidth().then(if (visible) Modifier.consumeWindowInsets(WindowInsets.statusBars) else Modifier)) { content() }
  }
}
