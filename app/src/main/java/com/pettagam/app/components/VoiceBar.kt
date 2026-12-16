package com.pettagam.app.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pettagam.app.lib.Kv
import com.pettagam.app.security.useAppLock
import com.pettagam.app.sms.openAppSettings
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.DialogButton
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.dialog
import com.pettagam.app.ui.pressable
import com.pettagam.app.ui.toast
import com.pettagam.app.voice.Voice

/** An answer to read aloud. A new `id` is a new answer; the same id again is not spoken twice. */
data class SpokenReply(val id: Int, val text: String)

private const val ALOUD = "ai.voice.aloud"

/**
 * Talking, in the place of the chat's text box: light and waves that follow the voice, and what you say shows live,
 * then goes to the chat as a normal question. It stays, thinking, until the answer is in. With the speaker off
 * (default) it then closes; with it on, the answer is read aloud and it listens again, hands-free. Stops all audio
 * on pause, on app lock and when it leaves. lang: "en" | "ta". `failed`: the last question couldn't be answered.
 */
@Composable
fun VoiceBar(lang: String, busy: Boolean, step: String?, failed: Boolean, reply: SpokenReply?, onAsk: (text: String, aloud: Boolean) -> Unit, onStop: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
  val ctx = LocalContext.current
  val voice = remember { Voice(ctx) }
  val ask by rememberUpdatedState(onAsk)
  val close by rememberUpdatedState(onClose)
  var aloud by remember { mutableStateOf(Kv.getItem(ALOUD) == "1") }
  var silent by remember { mutableIntStateOf(0) }
  val openedWith = remember { reply?.id }

  fun listen(): Unit = voice.listen(
    lang,
    onFinal = { silent = 0; ask(it, aloud) },
    onSilence = { silent++; if (silent < 2) listen() else { toast.info("Didn’t hear anything", "Tap the mic to try again, or type."); close() } },
  )

  fun refused() = dialog(
    "Microphone is off", "Allow it in settings to talk, or type your question.",
    listOf(DialogButton("Type instead", "cancel") { close() }, DialogButton("Open settings") { close(); openAppSettings() }),
  )
  val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) listen() else refused() }

  LaunchedEffect(Unit) {
    when {
      !voice.canListen -> { toast.info("Voice isn’t available on this phone", "You can type your question."); close() }
      ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> listen()
      else -> dialog(
        "Use the microphone?", "Pettagam listens only while you’re talking to it, to turn your question into text.",
        listOf(DialogButton("Not now", "cancel") { close() }, DialogButton("Allow") { launcher.launch(Manifest.permission.RECORD_AUDIO) }),
      )
    }
  }
  LaunchedEffect(busy) { if (busy) voice.thinking() else if (voice.phase == "thinking") voice.stop() }
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  LaunchedEffect(reply?.id) {
    if (reply == null || reply.id == openedWith) return@LaunchedEffect
    // Never talk from the background: the answer is in the chat.
    if (aloud && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) voice.speak(reply.text, lang) { listen() } else close()
  }
  LaunchedEffect(failed) { if (failed) close() } // the chat shows what went wrong, with "Try again"
  LaunchedEffect(useAppLock.locked) { if (useAppLock.locked) { voice.stop(); close() } }
  DisposableEffect(lifecycle) {
    // Not while the permission prompt is up: that pauses the screen too, but nothing is recording yet.
    val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_PAUSE && voice.phase != "idle") { voice.stop(); if (!busy) close() } }
    lifecycle.addObserver(observer)
    onDispose { lifecycle.removeObserver(observer); voice.destroy() }
  }

  val phase = if (busy) "thinking" else voice.phase
  val heard = voice.partial.takeIf { phase == "listening" && it.isNotBlank() }
  val status = when (phase) { "listening" -> "Listening…"; "thinking" -> step ?: "Thinking…"; "speaking" -> "Reading the answer"; else -> "Tap to talk" }
  val c = theme

  Box(modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
    VoiceGlow(phase, { voice.level }, Modifier.matchParentSize())
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      val line = voice.error ?: heard ?: voice.hint ?: status
      Box(Modifier.fillMaxWidth().heightIn(min = 56.dp), Alignment.Center) {
        Text(
          line, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, weight = 500, align = TextAlign.Center, maxLines = 4,
          px = if (line.length > 70) 17 else 21, line = if (line.length > 70) 24 else 28, color = if (voice.error != null) c.danger else if (heard != null) c.fg else c.fgMuted,
        )
      }
      Row(Modifier.fillMaxWidth().padding(top = 20.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        SmallButton("ms:keyboard", "Type instead") { voice.stop(); close() }
        Box(
          Modifier.pressable(0.92f, "light", label = when (phase) { "listening" -> "Send what I said"; "thinking" -> "Stop"; "speaking" -> "Interrupt and ask"; else -> "Start listening" }) {
            silent = 0
            when (phase) { "thinking" -> { onStop(); close() } "listening" -> voice.finishListening(); else -> listen() }
          }.size(112.dp),
          Alignment.Center,
        ) {
          VoiceOrb(phase, { voice.level }, Modifier.matchParentSize())
          // The icon says what is happening; the line below the orb says what a tap does.
          AnimatedContent(
            when (phase) { "thinking" -> "ms:auto_awesome"; "speaking" -> "ms:graphic_eq"; else -> "ms:mic" },
            transitionSpec = { (fadeIn(tween(200)) + scaleIn(tween(200), 0.7f)) togetherWith (fadeOut(tween(120)) + scaleOut(tween(120), 0.7f)) }, label = "phase",
          ) { Icon(it, 32, Color.White) }
        }
        SmallButton(if (aloud) "ms:volume_up" else "ms:volume_off", if (aloud) "Answers are read aloud. Tap to turn off" else "Read answers aloud", aloud) {
          aloud = !aloud
          Kv.setItem(ALOUD, if (aloud) "1" else "0")
          toast.info(if (aloud) "Answers will be read aloud" else "Answers show in the chat only", ms = 2000)
          if (!aloud && voice.phase == "speaking") { voice.stop(); close() }
        }
      }
      Text(
        when (phase) { "listening" -> "Tap when you’re done"; "thinking" -> "Tap to stop"; "speaking" -> "Tap to ask something else"; else -> "Ask about your money" },
        variant = Variant.Small, align = TextAlign.Center,
      )
    }
  }
}

@Composable
private fun SmallButton(icon: String, label: String, on: Boolean = false, onPress: () -> Unit) = Box(
  Modifier.pressable(0.9f, "selection", label = label, onPress = onPress).size(44.dp).background(if (on) theme.primarySoft else theme.surface, CircleShape).border(1.dp, theme.line, CircleShape), Alignment.Center,
) { Icon(icon, 20, if (on) theme.primary else theme.fgMuted) }
