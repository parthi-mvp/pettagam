package com.pettagam.app.sms

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.pettagam.app.App
import com.pettagam.app.ui.DialogButton
import com.pettagam.app.ui.dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The Expo app's modules/sms-reader: reads the device SMS inbox. Messages never leave the device:
 * they are parsed here and only the extracted transaction is stored.
 */

/** An inbox message (the id is the SMS provider's row id). */
typealias InboxSms = RawSms

/** Always true in the native app (the Expo app is false on iOS, web and Expo Go). */
const val isSmsReadingAvailable = true

fun hasSmsPermission() = App.ctx.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

/** Inbox messages received after `sinceMs` and up to `untilMs` (default: now), newest first. */
suspend fun readInbox(sinceMs: Long, limit: Int = 500, untilMs: Long? = null): List<InboxSms> = withContext(Dispatchers.IO) {
  if (!hasSmsPermission()) throw SecurityException("READ_SMS permission not granted")
  val out = mutableListOf<InboxSms>()
  App.ctx.contentResolver.query(
    Uri.parse("content://sms/inbox"),
    arrayOf("_id", "address", "body", "date"),
    "date > ? AND date <= ?",
    arrayOf(sinceMs.toString(), (untilMs ?: Long.MAX_VALUE).toString()),
    "date DESC",
  )?.use {
    val idIdx = it.getColumnIndexOrThrow("_id")
    val addrIdx = it.getColumnIndexOrThrow("address")
    val bodyIdx = it.getColumnIndexOrThrow("body")
    val dateIdx = it.getColumnIndexOrThrow("date")
    while (it.moveToNext() && out.size < limit) {
      out += RawSms(it.getString(idIdx), it.getString(addrIdx) ?: "", it.getString(bodyIdx) ?: "", it.getLong(dateIdx))
    }
  }
  out
}

/**
 * Notices of a card bill to come, from the month before a scan: one read before its day was over had to wait, and the
 * scans since start after it. buildCandidates leaves out the ones that are paid or already here.
 */
suspend fun earlierNotices(from: Long): List<InboxSms> = if (from <= 0) emptyList() else readInbox(from - 30 * 86_400_000L, 5000, from).filter { autopayNotice(it.body) != null }

/**
 * Ask for READ_SMS; `onResult(granted)`. Returns the function that asks. When Android says to explain
 * first, the Expo app's rationale is shown before the system prompt.
 */
@Composable
fun rememberSmsPermission(onResult: (Boolean) -> Unit): () -> Unit {
  val activity = LocalActivity.current
  val cb by rememberUpdatedState(onResult)
  val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { cb(it) }
  return remember(launcher, activity) {
    {
      val p = Manifest.permission.READ_SMS
      when {
        hasSmsPermission() -> cb(true)
        activity?.shouldShowRequestPermissionRationale(p) == true -> dialog(
          "Read bank SMS",
          "Allow reading SMS to auto-create entries from bank and card alerts. Messages are parsed on this device only.",
          listOf(DialogButton("Allow") { launcher.launch(p) }),
        )
        else -> launcher.launch(p)
      }
    }
  }
}

/** Live alerts need RECEIVE_SMS (and READ_SMS, to match the inbox copy); notifications need POST_NOTIFICATIONS on Android 13+. `onResult(RECEIVE_SMS granted)`. */
@Composable
fun rememberSmsPopupPermissions(onResult: (Boolean) -> Unit): () -> Unit {
  val cb by rememberUpdatedState(onResult)
  val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { cb(it[Manifest.permission.RECEIVE_SMS] == true) }
  return remember(launcher) {
    {
      val wanted = listOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS) +
        if (Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.POST_NOTIFICATIONS) else emptyList()
      launcher.launch(wanted.toTypedArray())
    }
  }
}

// ---- "Pop up new bank SMS": a quick-add card over other apps when a bank alert arrives ----

/** Turns the background SMS listener on or off (it runs even when the app is closed). */
fun setSmsPopupEnabled(on: Boolean) = SmsPopup.setEnabled(App.ctx, on)
fun isSmsPopupEnabled() = SmsPopup.isEnabled(App.ctx)

/** "Display over other apps": without it, alerts arrive as a notification you tap to open the card. */
fun canDrawOverlays() = Settings.canDrawOverlays(App.ctx)
fun openOverlaySettings() = App.ctx.startActivity(
  Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${App.ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
)

/** Close the quick-add card and return to whatever app was open. */
fun closeQuickAdd() = QuickAddActivity.close()

/** Developer: show the card (or only the notification) for a made-up SMS after `delayMs`. */
fun testSmsPopup(address: String, body: String, delayMs: Long, notificationOnly: Boolean) = SmsPopup.test(App.ctx, address, body, delayMs, notificationOnly)

/** React Native's Linking.openSettings(): this app's page in system settings. */
fun openAppSettings() = App.ctx.startActivity(
  Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${App.ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
)
