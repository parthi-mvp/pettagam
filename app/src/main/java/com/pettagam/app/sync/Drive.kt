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
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.IOException

// drive.appdata = a hidden, app-private folder in the user's own Google Drive.
// The app can't see the user's other files and nothing goes to any third-party server.
const val DRIVE_SCOPE = "https://www.googleapis.com/auth/drive.appdata"
private const val API = "https://www.googleapis.com/drive/v3"
private const val UPLOAD = "https://www.googleapis.com/upload/drive/v3"

private val http = OkHttpClient()
private val client get() = Identity.getAuthorizationClient(App.ctx)

/** The access token from the last authorization (Play services refreshes it; cleared on a 401). */
@Volatile private var cachedToken: String? = null

private fun request(account: String?, pick: Boolean): AuthorizationRequest = AuthorizationRequest.builder()
  .setRequestedScopes(listOf(Scope(DRIVE_SCOPE)))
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

/** Interactive Google sign-in with Drive app-folder access. The account's email, or null if cancelled. */
suspend fun signIn(): String? {
  var result: AuthorizationResult = try {
    client.authorize(request(null, pick = true)).await()
  } catch (e: ApiException) {
    throw authError(e) ?: return null
  }
  if (result.hasResolution()) {
    // Account picker and consent screen.
    val r = ActivityHost.launch(ActivityResultContracts.StartIntentSenderForResult(), IntentSenderRequest.Builder(result.pendingIntent!!).build())
    val data = r.data
    if (r.resultCode != Activity.RESULT_OK && data == null) return null
    result = try {
      client.getAuthorizationResultFromIntent(data)
    } catch (e: ApiException) {
      throw authError(e) ?: return null
    }
  }
  val token = result.accessToken ?: return null
  cachedToken = token
  // The account's address: Drive's own "about" works with just the app-folder scope.
  val about = JSONObject(call(Request.Builder().url("$API/about?fields=user").header("Authorization", "Bearer $token").build()))
  return about.getJSONObject("user").getString("emailAddress")
}

suspend fun signOut() {
  val t = cachedToken
  cachedToken = null
  if (t != null) runCatching { client.clearToken(ClearTokenRequest.builder().setToken(t).build()).await() }
}

/** Quietly gets a token for the connected account after an app restart (no UI); throws if it can't. */
private suspend fun token(): String {
  cachedToken?.let { return it }
  val account = getSetting(App.db, "drive_account")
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
      if (!res.isSuccessful) throw DriveError(res.code, text)
      text
    }
  } catch (e: IOException) {
    throw IOException("network: ${e.message ?: e}", e)
  }
}

private class DriveError(val code: Int, body: String) : Exception("Google Drive $code: $body")

private suspend fun driveFetch(url: HttpUrl, method: String = "GET", body: RequestBody? = null): String {
  suspend fun once() = call(Request.Builder().url(url).header("Authorization", "Bearer ${token()}").method(method, body).build())
  return try {
    once()
  } catch (e: DriveError) {
    if (e.code != 401) throw e
    // An expired or revoked token: drop it and ask Play services for a fresh one, once.
    signOut()
    once()
  }
}

private const val FIELDS = "id,name,modifiedTime,appProperties"

private fun fileOf(o: JSONObject) = RemoteFile(
  o.getString("id"), o.getString("name"), o.optString("modifiedTime", ""),
  o.optJSONObject("appProperties")?.let { p -> p.keys().asSequence().associateWith { p.getString(it) } },
)

private fun filesOf(a: JSONArray?) = (0 until (a?.length() ?: 0)).map { fileOf(a!!.getJSONObject(it)) }

private fun files(q: String, fields: String) = "$API/files".toHttpUrl().newBuilder()
  .addQueryParameter("spaces", "appDataFolder").addQueryParameter("q", q).addQueryParameter("fields", fields)

/** Pettagam's files in the app folder, only those changed after `since` (RFC 3339) when given. */
suspend fun listFiles(since: String? = null): List<RemoteFile> {
  val out = mutableListOf<RemoteFile>()
  var page = ""
  do {
    val url = files(listQuery(since), "nextPageToken,files($FIELDS)").addQueryParameter("pageSize", "1000")
      .apply { if (page.isNotEmpty()) addQueryParameter("pageToken", page) }.build()
    val json = JSONObject(driveFetch(url))
    out += filesOf(json.optJSONArray("files"))
    page = json.optString("nextPageToken", "")
  } while (page.isNotEmpty())
  return out
}

suspend fun findByName(name: String): RemoteFile? =
  filesOf(JSONObject(driveFetch(files("name = '$name' and trashed = false", "files($FIELDS)").build())).optJSONArray("files")).firstOrNull()

/** The file's JSON (a JSONObject), or null if it's gone (deleted by its phone's clean-up since it was listed). */
suspend fun download(id: String): Any? = try {
  JSONTokener(driveFetch("$API/files/$id?alt=media".toHttpUrl())).nextValue()
} catch (e: DriveError) {
  if (e.code == 404) null else throw e
}

/** Writes JSON to the named file in the app folder (replacing file `id` when given), with optional properties. */
suspend fun upload(name: String, body: String, id: String? = null, props: Map<String, String>? = null): RemoteFile {
  val boundary = "pettagam${System.currentTimeMillis()}"
  val propsJson = JSONObject(props ?: emptyMap<String, String>())
  val meta = if (id != null) JSONObject().put("appProperties", propsJson)
  else JSONObject().put("name", name).put("parents", JSONArray().put("appDataFolder")).put("mimeType", "application/json").put("appProperties", propsJson)
  val multipart = "--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n" +
    "--$boundary\r\nContent-Type: application/json\r\n\r\n$body\r\n--$boundary--"
  val url = "$UPLOAD/files${if (id != null) "/$id" else ""}".toHttpUrl().newBuilder()
    .addQueryParameter("uploadType", "multipart").addQueryParameter("fields", FIELDS).build()
  // Bytes, not a String body: OkHttp would add "; charset=utf-8" to the multipart type.
  val req = multipart.toByteArray(Charsets.UTF_8).toRequestBody("multipart/related; boundary=$boundary".toMediaType())
  return fileOf(JSONObject(driveFetch(url, if (id != null) "PATCH" else "POST", req)))
}

suspend fun remove(id: String) {
  try {
    driveFetch("$API/files/$id".toHttpUrl(), "DELETE")
  } catch (e: DriveError) {
    if (e.code != 404) throw e
  }
}
