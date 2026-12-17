package com.pettagam.app.screens

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.pettagam.app.App
import com.pettagam.app.components.Fact
import com.pettagam.app.db.Investment
import com.pettagam.app.db.getSetting
import com.pettagam.app.db.useLiveQuery
import com.pettagam.app.invest.KITE_AT
import com.pettagam.app.invest.KITE_REDIRECT
import com.pettagam.app.invest.KiteError
import com.pettagam.app.invest.deletedKite
import com.pettagam.app.invest.disconnectKite
import com.pettagam.app.invest.finishKiteLogin
import com.pettagam.app.invest.hasKiteKeys
import com.pettagam.app.invest.kiteLoginUrl
import com.pettagam.app.invest.kiteSignedIn
import com.pettagam.app.invest.restoreKite
import com.pettagam.app.invest.saveKiteKeys
import com.pettagam.app.invest.syncKite
import com.pettagam.app.lib.dateLabel
import com.pettagam.app.lib.haptic
import com.pettagam.app.nav.Params
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.DialogButton
import com.pettagam.app.ui.Field
import com.pettagam.app.ui.FormSection
import com.pettagam.app.ui.GlowHero
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.dialog
import com.pettagam.app.ui.toast
import kotlinx.coroutines.launch
import java.io.IOException

/** More → Zerodha Kite: your own free API key, a sign-in on the days you want fresh numbers, and holdings follow. */
@Composable
fun KiteScreen(@Suppress("UNUSED_PARAMETER") p: Params) {
  var keys by remember { mutableStateOf(hasKiteKeys()) }
  var signedIn by remember { mutableStateOf(kiteSignedIn()) }
  var last by remember { mutableStateOf<Long?>(null) }
  var login by remember { mutableStateOf(false) }
  var busy by remember { mutableStateOf(false) }
  var key by remember { mutableStateOf("") } // not rememberSaveable: secrets must never land in saved instance state
  var secret by remember { mutableStateOf("") }

  val deleted = useLiveQuery(listOf("investments")) { deletedKite(it) }.data

  LaunchedEffect(busy) { last = getSetting(App.db, KITE_AT)?.toLongOrNull() }

  /** With a request token: finish the sign-in first. */
  fun update(requestToken: String? = null) {
    busy = true
    App.scope.launch {
      try {
        if (requestToken != null) finishKiteLogin(requestToken)
        val n = syncKite(App.db)
        if (n != null) {
          haptic.success()
          toast.success("Updated from Kite", "$n ${if (n == 1) "holding" else "holdings"}")
        }
      } catch (e: Exception) {
        haptic.error()
        dialog(
          "Couldn’t update from Kite",
          when {
            e is KiteError && e.type == "TokenException" -> "Sign in to Kite again. If it keeps failing, check the API secret.\n\n${e.message}"
            e is KiteError -> "Kite said: ${e.message}"
            e is IOException -> "Check your internet connection and try again."
            else -> "Kite’s answer wasn’t what Pettagam expected. Nothing more was changed."
          },
        )
      } finally {
        signedIn = kiteSignedIn()
        busy = false
      }
    }
  }

  fun bringBack(inv: Investment) {
    App.scope.launch {
      restoreKite(App.db, inv)
      toast.success("${inv.name} is back")
      if (signedIn && !busy) update()
    }
  }

  fun disconnect() = dialog(
    "Disconnect Kite?", "Your API key and sign-in are removed from this phone. Investments already added stay.",
    listOf(
      DialogButton("Cancel", "cancel"),
      DialogButton("Disconnect", "destructive") {
        disconnectKite()
        CookieManager.getInstance().removeAllCookies(null)
        keys = false
        signedIn = false
      },
    ),
  )

  if (login) {
    BackHandler { login = false }
    KiteLogin { token ->
      login = false
      if (token != null) update(token) else toast.error("Kite sign-in didn’t finish")
    }
    return
  }

  Screen {
    val updated = last?.let { "Last updated ${dateLabel(it)}" }
    when {
      !keys -> GlowHero("ms:candlestick_chart", theme.primary, "Connect Zerodha Kite", "Brings in your stocks, ETFs and Coin mutual funds.")
      signedIn -> GlowHero("ms:candlestick_chart", theme.success, "Kite connected", updated ?: "Not updated yet") {
        Button(if (busy) "Updating…" else "Update now", { update() }, fullWidth = true, loading = busy, enabled = !busy)
      }
      else -> GlowHero("ms:candlestick_chart", theme.primary, "Sign in to update", listOfNotNull(updated, "Zerodha ends every sign-in at 6 AM.").joinToString("\n")) {
        Button(if (busy) "Updating…" else "Sign in to Kite", { login = true }, fullWidth = true, loading = busy, enabled = !busy)
      }
    }

    if (!keys) FormSection("Your free API key", card = true) {
      Text("1. Sign up at developers.kite.trade and create an app of type Personal (free).", variant = Variant.Small)
      Text("2. Enter your Zerodha client ID, and this as the redirect URL: $KITE_REDIRECT", variant = Variant.Small)
      Button("Copy redirect URL", {
        App.ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Redirect URL", KITE_REDIRECT))
        toast.success("Copied")
      }, variant = ButtonVariant.Secondary, fullWidth = true)
      Text("3. Copy the app’s API key and secret here.", variant = Variant.Small)
      Field("API key", key, { key = it }, capitalization = KeyboardCapitalization.None, autoCorrect = false)
      Field("API secret", secret, { secret = it }, visual = PasswordVisualTransformation(), keyboard = KeyboardType.Password, capitalization = KeyboardCapitalization.None, autoCorrect = false)
      Button("Save and sign in", {
        saveKiteKeys(key.trim(), secret.trim())
        key = ""
        secret = ""
        keys = true
        login = true
      }, fullWidth = true, enabled = key.isNotBlank() && secret.isNotBlank())
    }

    if (!deleted.isNullOrEmpty()) FormSection("Deleted Kite holdings", card = true) {
      Text("Updates skip these. Bring one back with its history.", variant = Variant.Small)
      for (inv in deleted) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Text(inv.name, Modifier.weight(1f), weight = 500, maxLines = 2)
        Button("Bring back", { bringBack(inv) }, size = ButtonSize.Sm, variant = ButtonVariant.Secondary, enabled = !busy)
      }
    }

    FormSection("How it works", card = true) {
      Fact("ms:sync", "#1D6FE0", "While you’re signed in, holdings and prices update when you open Pettagam.")
      Fact("ms:edit_note", "#C98A0B", "Kite shares totals, not past trades. New units are added as a buy and missing ones as a sell at the last price. Correct the date or amount in the investment’s history.")
      Fact("ms:content_copy", "#E4572E", "Already added a holding by hand? Delete one of the two, or it counts twice. A Kite one you delete stays away until you bring it back here.")
      Fact("lock", "#12A150", "Pettagam only reads holdings and never places orders. The key and sign-in stay encrypted on this phone.")
    }

    if (keys) Button("Disconnect Kite", ::disconnect, variant = ButtonVariant.Secondary, fullWidth = true, enabled = !busy)
  }
}

/** Zerodha's own sign-in page. It ends by opening the redirect URL, which is caught here and never loaded. */
@SuppressLint("SetJavaScriptEnabled") // Zerodha's page needs it; nothing of ours is exposed to the page
@Composable
private fun KiteLogin(onDone: (String?) -> Unit) = AndroidView(
  factory = { ctx ->
    WebView(ctx).apply {
      settings.javaScriptEnabled = true
      settings.domStorageEnabled = true
      webViewClient = object : WebViewClient() {
        private var done = false
        private fun caught(uri: Uri): Boolean {
          if (uri.host != Uri.parse(KITE_REDIRECT).host) return false
          if (!done) {
            done = true
            onDone(uri.getQueryParameter("request_token"))
          }
          return true
        }

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = caught(request.url) || request.url.scheme != "https"

        // Some redirects skip the callback above.
        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
          if (caught(Uri.parse(url))) view.stopLoading()
        }
      }
      loadUrl(kiteLoginUrl())
    }
  },
  modifier = Modifier.fillMaxSize().navigationBarsPadding().imePadding(),
  onRelease = { it.destroy() },
)
