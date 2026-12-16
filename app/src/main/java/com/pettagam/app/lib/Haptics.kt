package com.pettagam.app.lib

import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pettagam.app.App

/** Settings → Haptic feedback. On by default. */
object HapticsPreference {
  private const val KEY = "haptics.enabled"
  var enabled by mutableStateOf(Kv.getItem(KEY) != "0")
    private set

  fun set(on: Boolean) {
    enabled = on
    Kv.setItem(KEY, if (on) "1" else "0")
  }
}

/**
 * Haptics with intent: `selection` a value changed · `light` a primary action · `success` saved ·
 * `warning` a destructive confirm is coming · `error` an action failed.
 */
@Suppress("ClassName")
object haptic {
  private val vibrator: Vibrator by lazy {
    if (Build.VERSION.SDK_INT >= 31) App.ctx.getSystemService(VibratorManager::class.java).defaultVibrator
    else @Suppress("DEPRECATION") (App.ctx.getSystemService(Vibrator::class.java))
  }

  private fun fire(effect: () -> VibrationEffect) {
    if (HapticsPreference.enabled) runCatching { vibrator.vibrate(effect()) }
  }

  private fun predefined(id: Int, ms: Long) = fire {
    if (Build.VERSION.SDK_INT >= 29) VibrationEffect.createPredefined(id) else VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE)
  }

  // VibrationEffect.EFFECT_TICK = 2, EFFECT_CLICK = 0 (constants need API 29)
  fun selection() = predefined(2, 8)
  fun light() = predefined(2, 10)
  fun medium() = predefined(0, 18)
  fun success() = fire { VibrationEffect.createWaveform(longArrayOf(0, 35, 65, 21), intArrayOf(0, 250, 0, 180), -1) }
  fun warning() = fire { VibrationEffect.createWaveform(longArrayOf(0, 30, 40, 30, 50, 60), intArrayOf(0, 255, 0, 200, 0, 255), -1) }
  fun error() = fire { VibrationEffect.createWaveform(longArrayOf(0, 27, 45, 50), intArrayOf(0, 120, 0, 250), -1) }

  fun fire(kind: String?) = when (kind) {
    "selection" -> selection()
    "light" -> light()
    "medium" -> medium()
    "success" -> success()
    "warning" -> warning()
    "error" -> error()
    else -> Unit
  }
}
