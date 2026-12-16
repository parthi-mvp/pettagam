package com.pettagam.app.theme

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
import android.content.pm.PackageManager.DONT_KILL_APP

/** The launcher icon follows the palette: the manifest has one <activity-alias> per palette, and exactly one is enabled. */
object AppIcon {
  fun apply(ctx: Context, paletteId: String) {
    val pm = ctx.packageManager
    fun alias(id: String) = ComponentName(ctx, "com.pettagam.app.icon.$id")
    // Vault is the one the manifest enables, so its "default" state means on.
    fun isOn(id: String) = when (pm.getComponentEnabledSetting(alias(id))) {
      COMPONENT_ENABLED_STATE_ENABLED -> true
      COMPONENT_ENABLED_STATE_DEFAULT -> id == "vault"
      else -> false
    }
    // Enable the new one before disabling the rest, so the launcher never has zero entries.
    val ordered = PALETTES.sortedBy { it.id != paletteId }
    for (p in ordered) {
      val on = p.id == paletteId
      if (isOn(p.id) != on) pm.setComponentEnabledSetting(alias(p.id), if (on) COMPONENT_ENABLED_STATE_ENABLED else COMPONENT_ENABLED_STATE_DISABLED, DONT_KILL_APP)
    }
  }
}
