package com.pettagam.app.security

import android.app.KeyguardManager
import android.content.pm.PackageManager
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.pettagam.app.App
import com.pettagam.app.lib.Kv
import com.pettagam.app.sync.ActivityHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.coroutines.resume

data class LockOption(val value: Int, val label: String)

/** "Lock after": seconds the app may sit in the background before it asks again. */
val LOCK_AFTER = listOf(
  LockOption(0, "Immediately"), LockOption(60, "1 min"), LockOption(300, "5 min"), LockOption(900, "15 min"), LockOption(3600, "1 hour"),
)

private const val KEY = "security.app_lock"

/** Per-phone setting (not synced): each device decides its own lock. */
@Suppress("ClassName")
object useAppLock {
  var enabled by mutableStateOf(false)
    private set
  var lockAfter by mutableStateOf(0)
    private set
  /** Showing the lock screen now. */
  var locked by mutableStateOf(false)
    internal set

  private fun persist() = runCatching { Kv.setItem(KEY, JSONObject().put("enabled", enabled).put("lockAfter", lockAfter).toString()) }

  @JvmName("chooseEnabled") fun setEnabled(enabled: Boolean) {
    this.enabled = enabled
    persist()
  }

  @JvmName("chooseLockAfter") fun setLockAfter(s: Int) {
    lockAfter = s
    persist()
  }

  fun unlock() { locked = false }

  internal fun restore(enabled: Boolean, lockAfter: Int) {
    this.enabled = enabled
    this.lockAfter = lockAfter
    locked = enabled
  }
}

/** At start-up, before the first frame: a phone with the lock on opens locked. */
fun restoreAppLock() {
  try {
    val saved = Kv.getItem(KEY)?.let { JSONObject(it) } ?: return
    val lockAfter = LOCK_AFTER.find { it.value == saved.optInt("lockAfter", -1) }?.value ?: 0
    useAppLock.restore(saved.optBoolean("enabled", false), lockAfter)
  } catch (_: Exception) {
    // unreadable setting: leave the lock off rather than locking the user out
  }
}

// Background bookkeeping, kept outside Compose (lifecycle events fire while the UI is hidden).
private var backgroundedAt: Long? = null
private var paused = false

/**
 * Wrap the camera / photo picker (and its permission dialog) in pause…resume: the app goes to
 * the background for those, and coming back shouldn't ask for a fingerprint. A window, not a
 * one-shot flag, so a denied permission can't leave it armed for a later, real trip away.
 */
fun pauseAppLock() { paused = true }
fun resumeAppLock() {
  paused = false
  forgetShortTrip()
}

/** Home pressed in the picker, and back hours later, is a real trip away. */
private fun forgetShortTrip() { if (System.currentTimeMillis() - (backgroundedAt ?: return) < PICKER_MS) backgroundedAt = null }

fun noteBackground() {
  backgroundedAt = System.currentTimeMillis()
}

fun noteForeground() {
  if (paused) forgetShortTrip()
  val since = backgroundedAt
  backgroundedAt = null
  if (shouldLock(useAppLock.enabled, useAppLock.lockAfter, since, System.currentTimeMillis())) useAppLock.locked = true
}

/** Whether the phone has a PIN, pattern or password. A sensor that fails for a moment doesn't change this. */
fun phoneHasLock() = App.ctx.getSystemService(KeyguardManager::class.java).isDeviceSecure

data class BiometricSupport(val available: Boolean, val hardware: Boolean, val enrolled: Boolean, val name: String)

/** What the phone can do: whether a lock can be turned on, and what to call it. */
suspend fun biometricSupport(): BiometricSupport {
  val ctx = App.ctx
  val r = BiometricManager.from(ctx).canAuthenticate(BIOMETRIC_WEAK)
  val hardware = r != BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE && r != BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE && r != BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED
  val enrolled = r == BiometricManager.BIOMETRIC_SUCCESS
  val pm = ctx.packageManager
  val face = Build.VERSION.SDK_INT >= 29 && pm.hasSystemFeature(PackageManager.FEATURE_FACE)
  val finger = pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)
  val name = if (face && !finger) "face unlock" else if (finger && !face) "fingerprint" else "fingerprint or face"
  return BiometricSupport(hardware && enrolled, hardware, enrolled, name)
}

/** error (as expo-local-authentication names it): "user_cancel" | "lockout" | "not_enrolled" | "passcode_not_set" | "not_available" | … */
data class Authenticate(val success: Boolean, val error: String? = null)

private fun errorName(code: Int) = when (code) {
  BiometricPrompt.ERROR_CANCELED, BiometricPrompt.ERROR_USER_CANCELED, BiometricPrompt.ERROR_NEGATIVE_BUTTON -> "user_cancel"
  BiometricPrompt.ERROR_LOCKOUT, BiometricPrompt.ERROR_LOCKOUT_PERMANENT -> "lockout"
  BiometricPrompt.ERROR_NO_BIOMETRICS -> "not_enrolled"
  BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL -> "passcode_not_set"
  BiometricPrompt.ERROR_HW_NOT_PRESENT, BiometricPrompt.ERROR_HW_UNAVAILABLE -> "not_available"
  BiometricPrompt.ERROR_TIMEOUT -> "timeout"
  else -> "unknown"
}

/** Ask for the fingerprint / face (falls back to the phone's PIN or pattern). */
suspend fun authenticate(promptMessage: String): Authenticate = withContext(Dispatchers.Main) {
  // Not "not_available": the lock screen turns app lock off on that. No activity (yet) is not a phone without a lock.
  val activity = ActivityHost.activity ?: return@withContext Authenticate(false, "unknown")
  // The PIN screen is an activity of its own: coming back from it isn't a trip away.
  pauseAppLock()
  try {
    suspendCancellableCoroutine { cont ->
      val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
          if (cont.isActive) cont.resume(Authenticate(true))
        }

        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
          if (cont.isActive) cont.resume(Authenticate(false, errorName(errorCode)))
        }
      })
      cont.invokeOnCancellation { prompt.cancelAuthentication() }
      prompt.authenticate(
        BiometricPrompt.PromptInfo.Builder().setTitle(promptMessage).setSubtitle("Pettagam").setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL).build(),
      )
    }
  } finally {
    resumeAppLock()
  }
}
