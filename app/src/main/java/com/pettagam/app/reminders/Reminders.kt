package com.pettagam.app.reminders

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationManagerCompat
import com.pettagam.app.App
import com.pettagam.app.db.Db
import com.pettagam.app.lib.Kv
import com.pettagam.app.sync.ActivityHost
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

private const val KEY = "reminders.prefs"
internal const val CHANNEL = "reminders"
/** Ids of the alarms set by the last syncReminders, so the next one can cancel them. */
private const val SCHEDULED_KEY = "reminders.scheduled"

/** Per-phone setting (not synced): each phone decides whether it nags. */
@Suppress("ClassName")
object useReminderPrefs {
  private val saved = runCatching { JSONObject(Kv.getItem(KEY) ?: "{}") }.getOrDefault(JSONObject())
  var enabled by mutableStateOf(saved.optBoolean("enabled", false)); private set
  var daysBefore by mutableStateOf(saved.optInt("daysBefore", 2)); private set
  var hour by mutableStateOf(saved.optInt("hour", 9)); private set
  var bills by mutableStateOf(saved.optBoolean("bills", true)); private set

  fun set(enabled: Boolean? = null, daysBefore: Int? = null, hour: Int? = null, bills: Boolean? = null) {
    enabled?.let { this.enabled = it }
    daysBefore?.let { this.daysBefore = it }
    hour?.let { this.hour = it }
    bills?.let { this.bills = it }
    Kv.setItem(KEY, JSONObject().put("enabled", this.enabled).put("daysBefore", this.daysBefore).put("hour", this.hour).put("bills", this.bills).toString())
  }

  fun getState() = ReminderPrefs(enabled, daysBefore, hour, bills)
}

/** Asks for notification permission (Android 13+). True when reminders can be shown. */
suspend fun allowNotifications(): Boolean {
  if (NotificationManagerCompat.from(App.ctx).areNotificationsEnabled()) return true
  if (Build.VERSION.SDK_INT < 33) return false // blocked in settings: nothing to ask
  // When the system won't ask again it answers false straight away.
  return ActivityHost.launch(ActivityResultContracts.RequestPermission(), Manifest.permission.POST_NOTIFICATIONS) &&
    NotificationManagerCompat.from(App.ctx).areNotificationsEnabled()
}

internal fun ensureChannel(ctx: Context) {
  ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, "Bill reminders", NotificationManager.IMPORTANCE_DEFAULT))
}

internal const val ACTION_SHOW = "com.pettagam.app.REMINDER"

private fun alarmIntent(ctx: Context, id: String) =
  Intent(ctx, ReminderReceiver::class.java).setAction(ACTION_SHOW).setData(Uri.parse("pettagam-reminder:${Uri.encode(id)}"))

private val running = Mutex()

/**
 * Rebuilds every scheduled reminder from the current data: cancel all, schedule the plan. Cheap
 * (a few dozen at most) and always right, so it simply runs after any change. Returns how many.
 * Inexact alarms (no exact-alarm permission); a reminder may come a few minutes late in Doze.
 */
suspend fun syncReminders(db: Db): Int = running.withLock { // one at a time; a change during a run waits for it
  val ctx = App.ctx
  val alarms = ctx.getSystemService(AlarmManager::class.java)
  val prefs = useReminderPrefs.getState()
  val old = runCatching { JSONArray(Kv.getItem(SCHEDULED_KEY) ?: "[]") }.getOrDefault(JSONArray())
  for (i in 0 until old.length()) {
    PendingIntent.getBroadcast(ctx, 0, alarmIntent(ctx, old.getString(i)), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)?.let {
      alarms.cancel(it)
      it.cancel()
    }
  }
  Kv.setItem(SCHEDULED_KEY, "[]")
  if (!prefs.enabled || !NotificationManagerCompat.from(ctx).areNotificationsEnabled()) return@withLock 0
  ensureChannel(ctx)
  val plan = planReminders(collectDues(db), prefs)
  for (p in plan) {
    val intent = alarmIntent(ctx, p.id).putExtra("id", p.id).putExtra("title", p.title).putExtra("body", p.body).putExtra("url", p.url)
    val pi = PendingIntent.getBroadcast(ctx, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, p.at, pi)
  }
  Kv.setItem(SCHEDULED_KEY, JSONArray(plan.map { it.id }).toString())
  plan.size
}
