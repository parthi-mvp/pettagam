package com.pettagam.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import com.pettagam.app.components.AppLockGate
import com.pettagam.app.components.BackgroundTasks
import com.pettagam.app.components.OfflineFrame
import com.pettagam.app.nav.AppNav
import com.pettagam.app.nav.router
import com.pettagam.app.nav.setStatusIcons
import com.pettagam.app.onboarding.WelcomeSeen
import com.pettagam.app.screens.WelcomeScreen
import com.pettagam.app.sync.AutoSync
import com.pettagam.app.theme.PettagamTheme
import com.pettagam.app.theme.theme as tokens // Activity has its own `theme`
import com.pettagam.app.ui.AppToaster
import com.pettagam.app.ui.DialogHost

class MainActivity : FragmentActivity() { // FragmentActivity: BiometricPrompt needs it
  override fun onCreate(savedInstanceState: Bundle?) {
    var loaded by mutableStateOf(false)
    installSplashScreen().setKeepOnScreenCondition { !loaded }
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    if (savedInstanceState == null) openUrl(intent)
    setContent {
      LaunchedEffect(Unit) { App.dbReady.await(); loaded = true }
      PettagamTheme {
        val dark = tokens.dark
        LaunchedEffect(dark) { setStatusIcons(this@MainActivity, light = dark) }
        Box(Modifier.fillMaxSize().background(tokens.canvas)) {
          if (loaded) {
            AutoSync()
            OfflineFrame { if (WelcomeSeen.seen) AppNav() else WelcomeScreen() }
            BackgroundTasks()
            AppLockGate(ready = WelcomeSeen.seen)
          }
          AppToaster()
          DialogHost()
        }
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    openUrl(intent)
  }

  /** Notifications carry the screen to open ("/accounts", "/investment/…"). */
  private fun openUrl(i: Intent) = i.getStringExtra("url")?.takeIf { it.startsWith("/") }?.let { router.push(it) }
}
