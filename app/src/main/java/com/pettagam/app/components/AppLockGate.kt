package com.pettagam.app.components

import androidx.activity.compose.LocalActivity
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pettagam.app.App
import com.pettagam.app.lib.haptic
import com.pettagam.app.security.authenticate
import com.pettagam.app.security.biometricSupport
import com.pettagam.app.security.noteBackground
import com.pettagam.app.security.noteForeground
import com.pettagam.app.security.phoneHasLock
import com.pettagam.app.security.useAppLock
import com.pettagam.app.theme.Duration
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.HeroBackdrop
import com.pettagam.app.ui.PressableScale
import com.pettagam.app.ui.RadiusButton
import com.pettagam.app.ui.Size
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.toast
import kotlinx.coroutines.launch

private var prompting = false

/**
 * App lock: covers the whole app while locked, and also whenever the app isn't in front (so the
 * recent-apps preview never shows balances). Asks for the fingerprint / face as soon as it shows.
 */
@Composable
fun AppLockGate(ready: Boolean) {
  val c = theme
  val lock = useAppLock
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  val activity = LocalActivity.current
  var active by remember { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
  var message by remember { mutableStateOf<String?>(null) }
  var method by remember { mutableStateOf("fingerprint") }

  DisposableEffect(lifecycle) {
    val observer = LifecycleEventObserver { _, e ->
      // Only a real trip away (stopped) counts; a dialog over the app or the unlock prompt only pauses it.
      when (e) {
        Lifecycle.Event.ON_STOP -> noteBackground()
        Lifecycle.Event.ON_RESUME -> noteForeground()
        else -> Unit
      }
      active = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
    }
    lifecycle.addObserver(observer)
    onDispose { lifecycle.removeObserver(observer) }
  }

  LaunchedEffect(lock.enabled) {
    if (lock.enabled) runCatching { method = biometricSupport().name }
  }

  fun tryUnlock() {
    if (prompting) return
    prompting = true
    // Not tied to this screen's effects: the prompt itself can pause the activity.
    App.scope.launch {
      try {
        val res = authenticate("Unlock Pettagam")
        // Messages change only after the prompt answers.
        message = null
        if (res.success) {
          haptic.success()
          lock.unlock()
        } else if (res.error == "lockout") {
          message = "Too many attempts. Wait a moment, or unlock your phone with its PIN first."
        } else if (res.error != "user_cancel" && phoneHasLock()) {
          message = "That didn’t work. Try again."
        } else if (res.error == "not_enrolled" || res.error == "passcode_not_set" || res.error == "not_available") {
          // The phone no longer has any lock to check against: keeping the app locked would shut the
          // owner out for good, so turn app lock off and let them in.
          lock.setEnabled(false)
          lock.unlock()
          toast.info("App lock turned off", "This phone has no fingerprint, face or screen lock any more.")
        }
      } catch (e: Exception) {
        message = e.message ?: e.toString()
      } finally {
        prompting = false
      }
    }
  }

  // Prompt as soon as the lock is showing and the app is in front.
  LaunchedEffect(ready, lock.enabled, lock.locked, active) {
    if (ready && lock.enabled && lock.locked && active) tryUnlock()
  }

  val shown = ready && lock.enabled && (lock.locked || !active)
  // Android 13+: the recent-apps preview is blank while app lock is on (the cover may not be drawn in time).
  LaunchedEffect(lock.enabled) { if (Build.VERSION.SDK_INT >= 33) activity?.setRecentsScreenshotEnabled(!lock.enabled) }

  val visible = remember { MutableTransitionState(false) }
  SideEffect { visible.targetState = shown }
  if (!visible.currentState && !visible.targetState) return
  // A window of its own: sheets and dialogs are windows above the activity's content, and must not show over the lock.
  // Back on the lock screen leaves the app rather than moving the hidden screens behind it.
  Dialog(
    { if (lock.locked) activity?.moveTaskToBack(true) },
    DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
  ) {
    (LocalView.current.parent as? DialogWindowProvider)?.window?.setDimAmount(0f)
    AnimatedVisibility(visible, enter = fadeIn(tween(Duration.PRESS)), exit = fadeOut(tween(Duration.RELEASE))) {
      Box(
        Modifier.fillMaxSize().background(c.hero)
          // Swallow every touch: nothing under the cover is reachable.
          .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } },
      ) {
        HeroBackdrop(Modifier.matchParentSize())
        Column(
          Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 32.dp),
          Arrangement.spacedBy(20.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
        ) {
          Box(
            Modifier.size(104.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.10f)).border(1.dp, Color.White.copy(alpha = 0.15f), CircleShape),
            Alignment.Center,
          ) { ChestMark(54, c.brass) }
          Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Pettagam is locked", Modifier.semantics { heading() }, Variant.Display, tone = Tone.OnHero, px = 26, line = 32)
            Text(
              if (lock.locked) "Use your $method to open your strongbox." else "Your strongbox is hidden while Pettagam is in the background.",
              variant = Variant.Body, color = c.onHeroMuted, align = TextAlign.Center,
            )
          }
          message?.let { Text(it, variant = Variant.Small, color = c.heroNegative, align = TextAlign.Center) }
          if (lock.locked) {
            PressableScale(
              ::tryUnlock, Modifier.clip(RadiusButton).background(Color.White).height(48.dp), outer = Modifier.padding(top = 8.dp).fillMaxWidth(), hapticKind = "light",
            ) {
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon("lock", 18, c.hero, 2.2f)
                Text("Unlock", weight = 600, size = Size.Xl, color = c.hero)
              }
            }
          }
        }
      }
    }
  }
}
