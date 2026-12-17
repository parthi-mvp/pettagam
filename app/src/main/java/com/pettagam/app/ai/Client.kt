package com.pettagam.app.ai

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pettagam.app.lib.Kv
import com.pettagam.app.security.SecureStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException

// The API key lives only in the device keystore; it is never backed up.
// One per address: a key is only ever sent to the company it belongs to.
internal fun keyName(baseUrl: String) = if (isClaude(baseUrl)) "ai.apiKey.claude" else "ai.apiKey.${baseUrl.trim().toHttpUrlOrNull()?.host ?: "none"}"

/** Before, all but Claude shared one: it belongs to the address saved with it. */
private fun adoptOldKey(baseUrl: String) = runCatching {
  val old = SecureStore.getItem("ai.apiKey") ?: return@runCatching
  if (!isClaude(baseUrl)) SecureStore.setItem(keyName(baseUrl), old)
  SecureStore.deleteItem("ai.apiKey")
}
private const val CONF = "ai.config"

/** lang: "en" | "ta" */
data class AiConfig(
  val enabled: Boolean, val sms: Boolean, val lang: String, val baseUrl: String, val model: String,
  /** Ask may see single transactions (merchant, amount, date), not only totals. Opt-in. */
  val transactions: Boolean = false,
  /** …and the notes typed on them. Opt-in. */
  val notes: Boolean = false,
)

// SMS off by default: bank alerts are the most personal thing the AI could see, so it's opt-in.
val AI_DEFAULTS = AiConfig(enabled = false, sms = false, lang = "en", baseUrl = "https://api.openai.com/v1", model = "gpt-6-luna")

data class AiState(val enabled: Boolean, val sms: Boolean, val lang: String, val baseUrl: String, val model: String, val hasKey: Boolean,
  val transactions: Boolean = false, val notes: Boolean = false,
)

private fun loadConfig(): AiConfig = try {
  val j = JSONObject(Kv.getItem(CONF) ?: "{}")
  AiConfig(
    j.optBoolean("enabled", AI_DEFAULTS.enabled), j.optBoolean("sms", AI_DEFAULTS.sms), j.optString("lang", AI_DEFAULTS.lang),
    j.optString("baseUrl", AI_DEFAULTS.baseUrl), j.optString("model", AI_DEFAULTS.model),
    j.optBoolean("transactions"), j.optBoolean("notes"),
  )
} catch (e: Exception) {
  AI_DEFAULTS
}

/**
 * More → AI assistant. Claude, or any OpenAI-compatible endpoint (OpenAI, Luna, OpenRouter…). Compose state, so
 * `useAi(::aiReady)` / `aiReady()` in a composable recompose when settings change.
 */
@Suppress("ClassName")
object useAi {
  private var state by mutableStateOf(
    loadConfig().also { adoptOldKey(it.baseUrl) }.let { AiState(it.enabled, it.sms, it.lang, it.baseUrl, it.model, hasKeyFor(it.baseUrl), it.transactions, it.notes) },
  )

  /** Is a key saved for this provider? */
  fun hasKeyFor(baseUrl: String) = runCatching { SecureStore.getItem(keyName(baseUrl)) != null }.getOrDefault(false)

  @JvmName("currentState") fun getState(): AiState = state

  @Composable
  operator fun invoke(): AiState = state

  @Composable
  operator fun <T> invoke(select: (AiState) -> T): T = select(state)

  /** Saves the settings and keeps the key. */
  suspend fun save(conf: AiConfig) = write(conf, keep = true, apiKey = null)

  /** Saves the settings; a key replaces the stored one, null removes it. */
  suspend fun save(conf: AiConfig, apiKey: String?) = write(conf, keep = false, apiKey = apiKey)

  private suspend fun write(conf: AiConfig, keep: Boolean, apiKey: String?) {
    withContext(Dispatchers.IO) {
      Kv.setItem(CONF, JSONObject().put("enabled", conf.enabled).put("sms", conf.sms).put("lang", conf.lang).put("baseUrl", conf.baseUrl).put("model", conf.model)
        .put("transactions", conf.transactions).put("notes", conf.notes).toString())
      if (!keep) if (apiKey == null) SecureStore.deleteItem(keyName(conf.baseUrl)) else if (apiKey.isNotEmpty()) SecureStore.setItem(keyName(conf.baseUrl), apiKey)
    }
    state = AiState(conf.enabled, conf.sms, conf.lang, conf.baseUrl, conf.model, if (keep) hasKeyFor(conf.baseUrl) else !apiKey.isNullOrEmpty(), conf.transactions, conf.notes)
  }
}

fun aiReady(s: AiState = useAi.getState()) = s.enabled && s.hasKey && s.model.isNotEmpty()
fun aiSmsReady(s: AiState = useAi.getState()) = aiReady(s) && s.sms

/** role: "system" | "user" | "assistant". `image` (a data: URL) sends a picture instead of text. */
data class Message(val role: String, val content: String = "", val image: String? = null)

// photos and long summaries can be slow: one 60 s limit for the whole call, as the TS AbortController
// (OkHttp's default 10 s read timeout would cut off a model that is still thinking).
private val http = OkHttpClient.Builder().callTimeout(60, TimeUnit.SECONDS).readTimeout(0, TimeUnit.SECONDS).writeTimeout(0, TimeUnit.SECONDS).build()

/** Claude thinks before it answers, so a hard question can take longer; so do photos and long documents. */
private val patient = http.newBuilder().callTimeout(150, TimeUnit.SECONDS).build()

/** The provider answered with an error. */
class AiHttpException(val code: Int, message: String) : Exception(message)

/** One chat completion. `override` + `apiKey` let Settings test unsaved values. */
suspend fun chat(messages: List<Message>, json: Boolean = false, override: AiConfig? = null, apiKey: String? = null): String {
  val body = JSONObject().put(
    "messages",
    JSONArray(
      messages.map { m ->
        JSONObject().put("role", m.role).put(
          "content",
          if (m.image != null) JSONArray().put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", m.image))) else m.content,
        )
      },
    ),
  )
  if (json) body.put("response_format", JSONObject().put("type", "json_object"))
  val text = complete(body, override, apiKey).opt("content") as? String
  if (text.isNullOrEmpty()) throw Exception("The AI returned an empty answer")
  return text
}

/** Sends a chat/completions body (the model is added here) and returns the reply's message. Cancelling the coroutine drops the request. */
suspend fun complete(body: JSONObject, override: AiConfig? = null, apiKey: String? = null): JSONObject {
  val s = override ?: useAi.getState().let { AiConfig(it.enabled, it.sms, it.lang, it.baseUrl, it.model) }
  val key = apiKey?.ifEmpty { null } ?: withContext(Dispatchers.IO) { SecureStore.getItem(keyName(s.baseUrl)) }
  if (key.isNullOrEmpty()) throw Exception("Add an API key in More → AI assistant")
  val claude = isClaude(s.baseUrl)
  val json = body.has("response_format")
  var sent = ""
  val req = Request.Builder().url(s.baseUrl.trim().replace(Regex("/+$"), "") + if (claude) "/messages" else "/chat/completions").apply {
    if (claude) claudeHeaders(key, s.model).forEach { (k, v) -> header(k, v) } else header("Authorization", "Bearer $key")
    val payload = if (claude) toClaude(body, s.model) else body.put("model", s.model)
    sent = payload.toString()
    post(sent.toRequestBody("application/json".toMediaType()))
  }.build()
  return suspendCancellableCoroutine { cont ->
    val call = (if (claude || sent.length > 200_000) patient else http).newCall(req)
    cont.invokeOnCancellation { call.cancel() }
    call.enqueue(object : Callback {
      override fun onFailure(call: Call, e: IOException) {
        if (cont.isActive) cont.resumeWithException(if (e is InterruptedIOException) Exception("The AI took too long to answer") else e)
      }

      override fun onResponse(call: Call, response: Response) {
        val r = runCatching {
          response.use { res ->
            val data = runCatching { JSONObject(res.body.string()) }.getOrNull()
            if (!res.isSuccessful) throw AiHttpException(res.code, data?.optJSONObject("error")?.optString("message")?.ifEmpty { null } ?: "AI request failed (${res.code})")
            if (claude) return@use fromClaude(data ?: throw Exception("The AI returned an empty answer"), json)
            data?.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message") ?: throw Exception("The AI returned an empty answer")
          }
        }
        if (cont.isActive) cont.resumeWith(r)
      }
    })
  }
}
