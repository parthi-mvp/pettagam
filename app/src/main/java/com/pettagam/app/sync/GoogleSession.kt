package com.pettagam.app.sync

import android.accounts.Account
import android.app.Activity
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.pettagam.app.App
import com.pettagam.app.db.getSetting
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import java.io.IOException

class GoogleError(api: String, val code: Int, body: String) : Exception("$api $code: $body")

/**
 * One Google permission (`scope`) on one account, through Play services: Drive backup and Gmail each have their
 * own, so connecting one never asks for the other. `accountKey`: the setting that holds the connected address.
 */
class GoogleSession(private val api: String, private val scope: String, private val accountKey: String) {
  private val http = OkHttpClient()
  private val client get() = Identity.getAuthorizationClient(App.ctx)

  /** The access token from the last authorization (Play services refreshes it; cleared on a 401). */
  @Volatile private var cachedToken: String? = null

  private fun request(account: String?, pick: Boolean): AuthorizationRequest = AuthorizationRequest.builder()
    .setRequestedScopes(listOf(Scope(scope)))
    .apply {
      if (account != null) setAccount(Account(account, "com.google"))
      if (pick) setPrompt(AuthorizationRequest.Prompt.SELECT_ACCOUNT)
    }
    .build()

  /** Play services' failures as errors describeSyncError knows; null = the person cancelled. */
  private fun authError(e: ApiException): Exception? = when (e.statusCode) {
    CommonStatusCodes.DEVELOPER_ERROR -> Exception("DEVELOPER_ERROR: this build’s package + SHA-1 isn’t registered for Google sign-in")
    CommonStatusCodes.CANCELED, 12501 -> null // 12501 = GoogleSignInStatusCodes.SIGN_IN_CANCELLED
    CommonStatusCodes.NETWORK_ERROR -> IOException("network error: ${e.message}")
    CommonStatusCodes.SIGN_IN_REQUIRED -> Exception("SIGN_IN_REQUIRED")
    else -> Exception("Google sign-in ${e.statusCode}: ${e.message}")
  }

  /** Account picker and consent screen. False if the person cancelled. */
  suspend fun signIn(): Boolean {
    var result: AuthorizationResult = try {
      client.authorize(request(null, pick = true)).await()
    } catch (e: ApiException) {
      throw authError(e) ?: return false
    }
    if (result.hasResolution()) {
      val r = ActivityHost.launch(ActivityResultContracts.StartIntentSenderForResult(), IntentSenderRequest.Builder(result.pendingIntent!!).build())
      val data = r.data
      if (r.resultCode != Activity.RESULT_OK && data == null) return false
      result = try {
        client.getAuthorizationResultFromIntent(data)
      } catch (e: ApiException) {
        throw authError(e) ?: return false
      }
    }
    cachedToken = result.accessToken ?: return false
    return true
  }

  /** Forgets the token on this phone. */
  suspend fun signOut() {
    val t = cachedToken
    cachedToken = null
    if (t != null) runCatching { client.clearToken(ClearTokenRequest.builder().setToken(t).build()).await() }
  }

  /** Quietly gets a token for the connected account after an app restart (no UI); throws if it can't. */
  private suspend fun token(): String {
    cachedToken?.let { return it }
    val account = getSetting(App.db, accountKey)
    val r = try {
      client.authorize(request(account, pick = false)).await()
    } catch (e: ApiException) {
      throw authError(e) ?: Exception("SIGN_IN_REQUIRED")
    }
    if (r.hasResolution()) throw Exception("SIGN_IN_REQUIRED")
    return (r.accessToken ?: throw Exception("SIGN_IN_REQUIRED")).also { cachedToken = it }
  }

  /** Runs a request; the body text. Network failures read as such ("network: …") for describeSyncError. */
  private suspend fun call(req: Request): String = withContext(Dispatchers.IO) {
    try {
      http.newCall(req).execute().use { res ->
        val text = res.body.string()
        if (!res.isSuccessful) throw GoogleError(api, res.code, text)
        text
      }
    } catch (e: IOException) {
      throw IOException("network: ${e.message ?: e}", e)
    }
  }

  suspend fun fetch(url: HttpUrl, method: String = "GET", body: RequestBody? = null): String {
    suspend fun once() = call(Request.Builder().url(url).header("Authorization", "Bearer ${token()}").method(method, body).build())
    return try {
      once()
    } catch (e: GoogleError) {
      if (e.code != 401) throw e
      // An expired or revoked token: drop it and ask Play services for a fresh one, once.
      signOut()
      once()
    }
  }
}
