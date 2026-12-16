package com.pettagam.app.lib

import android.content.Context
import androidx.core.content.edit
import com.pettagam.app.App

/** Small device-only preferences (the Expo app's expo-sqlite/kv-store; same keys). */
object Kv {
  private val prefs by lazy { App.ctx.getSharedPreferences("kv", Context.MODE_PRIVATE) }
  fun getItem(key: String): String? = prefs.getString(key, null)
  fun setItem(key: String, value: String) = prefs.edit { putString(key, value) }
  fun removeItem(key: String) = prefs.edit { remove(key) }
}
