package com.pettagam.app.sync

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

// drive.appdata = a hidden, app-private folder in the user's own Google Drive.
// The app can't see the user's other files and nothing goes to any third-party server.
const val DRIVE_SCOPE = "https://www.googleapis.com/auth/drive.appdata"
private const val API = "https://www.googleapis.com/drive/v3"
private const val UPLOAD = "https://www.googleapis.com/upload/drive/v3"

private val drive = GoogleSession("Google Drive", DRIVE_SCOPE, "drive_account")

private suspend fun driveFetch(url: HttpUrl, method: String = "GET", body: RequestBody? = null) = drive.fetch(url, method, body)

/** Interactive Google sign-in with Drive app-folder access. The account's email, or null if cancelled. */
suspend fun signIn(): String? {
  if (!drive.signIn()) return null
  // The account's address: Drive's own "about" works with just the app-folder scope.
  return JSONObject(driveFetch("$API/about?fields=user".toHttpUrl())).getJSONObject("user").getString("emailAddress")
}

suspend fun signOut() = drive.signOut()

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
} catch (e: GoogleError) {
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
  } catch (e: GoogleError) {
    if (e.code != 404) throw e
  }
}
