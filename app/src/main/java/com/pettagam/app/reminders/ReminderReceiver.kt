package com.pettagam.app.reminders

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.pettagam.app.App
import com.pettagam.app.MainActivity
import com.pettagam.app.R
import com.pettagam.app.theme.hex
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.launch

/** Shows a scheduled reminder; after a reboot or an app update (alarms are gone) schedules them again. */
class ReminderReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    when (intent.action) {
      ACTION_SHOW -> show(context, intent)
      Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
        val done = goAsync()
        App.scope.launch {
          try {
            App.dbReady.await()
            syncReminders(App.db)
          } catch (_: Exception) {
          } finally {
            done.finish()
          }
        }
      }
    }
  }

  @SuppressLint("MissingPermission") // checked: areNotificationsEnabled is false without it
  private fun show(ctx: Context, intent: Intent) {
    val nm = NotificationManagerCompat.from(ctx)
    if (!nm.areNotificationsEnabled()) return
    val id = intent.getStringExtra("id") ?: return
    val body = intent.getStringExtra("body") ?: ""
    ensureChannel(ctx)
    // Tapping opens the reminder's screen (MainActivity reads "url").
    val open = Intent(ctx, MainActivity::class.java).putExtra("url", intent.getStringExtra("url")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val n = NotificationCompat.Builder(ctx, CHANNEL)
      .setSmallIcon(R.drawable.ic_stat_pettagam)
      .setColor(hex("#d4a23f").toArgb())
      .setContentTitle(intent.getStringExtra("title"))
      .setContentText(body)
      .setStyle(NotificationCompat.BigTextStyle().bigText(body))
      .setAutoCancel(true)
      .setContentIntent(PendingIntent.getActivity(ctx, id.hashCode(), open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
      .build()
    nm.notify(id, 0, n)
  }
}
