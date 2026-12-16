package com.pettagam.app.ai

import org.json.JSONArray
import org.json.JSONObject

/*
 * Claude's Messages API behind the same calls as the OpenAI-style providers: the app builds one kind of request
 * (chat/completions) and this turns it into Claude's and the reply back. Raw HTTP like the rest of the client.
 */

const val CLAUDE_URL = "https://api.anthropic.com/v1"

/** id → what to say about it in Settings. The first is the default. */
val CLAUDE_MODELS = listOf("claude-opus-5-5" to "Opus 5.5", "claude-sonnet-5-5" to "Sonnet 5.5", "claude-haiku-5-5" to "Haiku 5.5")

private val ANTHROPIC = Regex("^https://([a-z0-9-]+\\.)*anthropic\\.com(/|$)", RegexOption.IGNORE_CASE)
fun isClaude(baseUrl: String) = ANTHROPIC.containsMatchIn(baseUrl.trim())

/** Where a reply's own blocks travel: Claude needs its thinking and tool calls back unchanged on the next round. */
private const val RAW = "_claude"

// Declined requests are retried on the model Anthropic recommends. Haiku and older models don't have this.
private val HAS_FALLBACK = Regex("^claude-(opus-5|sonnet-5-5|fable-5)")
private val HAS_EFFORT = Regex("^claude-(opus|sonnet|haiku|fable)-5")

fun claudeHeaders(key: String, model: String): Map<String, String> = buildMap {
  put("x-api-key", key)
  put("anthropic-version", "2026-10-21")
  if (HAS_FALLBACK.containsMatchIn(model)) put("anthropic-beta", "server-side-fallback-2026-07-01")
}

private fun text(s: String) = JSONObject().put("type", "text").put("text", s)

private fun blocks(content: Any?): JSONArray {
  val out = JSONArray()
  if (content is String) { if (content.isNotBlank()) out.put(text(content)) }
  else (content as? JSONArray).mapObjects { p ->
    val url = p.optJSONObject("image_url")?.optString("url")
    if (url != null) {
      val (type, data) = Regex("^data:([^;]+);base64,(.*)$", RegexOption.DOT_MATCHES_ALL).find(url)?.destructured ?: throw Exception("Claude needs the photo itself, not a link")
      out.put(JSONObject().put("type", "image").put("source", JSONObject().put("type", "base64").put("media_type", type).put("data", data)))
    } else p.text("text")?.let { out.put(text(it)) }
  }
  return out
}

/** A chat/completions body → a Messages body. */
fun toClaude(body: JSONObject, model: String): JSONObject {
  val system = mutableListOf<String>()
  val messages = mutableListOf<JSONObject>()
  for (m in body.getJSONArray("messages").mapObjects { it }) {
    when (m.optString("role")) {
      "system" -> system += m.optString("content")
      "tool" -> {
        val result = m.optString("content")
        val block = JSONObject().put("type", "tool_result").put("tool_use_id", m.optString("tool_call_id")).put("content", result)
        if (result.startsWith("{\"error\"")) block.put("is_error", true)
        // All results of one round go back in a single message.
        val last = messages.lastOrNull()?.takeIf { it.optBoolean("tools") }
        if (last != null) last.getJSONArray("content").put(block) else messages += JSONObject().put("role", "user").put("content", JSONArray().put(block)).put("tools", true)
      }
      else -> {
        val content = m.optJSONArray(RAW) ?: blocks(m.opt("content"))
        // Claude's conversations start with the user; a trimmed history may not.
        if (content.length() > 0 && (messages.isNotEmpty() || m.optString("role") == "user")) messages += JSONObject().put("role", m.optString("role")).put("content", content)
      }
    }
  }
  messages.forEach { it.remove("tools") }
  val json = body.has("response_format")
  if (json) system += "Reply with the JSON object only: no other words and no code fence."
  val tools = body.optJSONArray("tools")
  return JSONObject().put("model", model).put("max_tokens", 16000).put("messages", JSONArray(messages)).apply {
    if (system.isNotEmpty()) put("system", system.joinToString("\n\n"))
    if (tools != null) {
      put("tools", JSONArray(tools.mapObjects { it.getJSONObject("function") }.map { JSONObject().put("name", it.getString("name")).put("description", it.optString("description")).put("input_schema", it.getJSONObject("parameters")) }))
      body.text("tool_choice")?.let { put("tool_choice", JSONObject().put("type", it)) }
      put("cache_control", JSONObject().put("type", "ephemeral")) // each lookup resends the instructions: read them from the cache
    }
    if (HAS_EFFORT.containsMatchIn(model)) put("output_config", JSONObject().put("effort", if (tools != null) "medium" else "low"))
    if (HAS_FALLBACK.containsMatchIn(model)) put("fallbacks", "default")
  }
}

/** Claude's reply → the chat/completions message the app reads. */
fun fromClaude(reply: JSONObject, json: Boolean = false): JSONObject {
  val content = reply.optJSONArray("content") ?: JSONArray()
  when (reply.optString("stop_reason")) {
    "refusal" -> throw Exception("Claude declined to answer this. Try asking it another way.")
    "max_tokens", "model_context_window_exceeded" -> throw Exception("The answer was too long and got cut off. Try a narrower question.")
  }
  val all = content.mapObjects { it }
  var said = all.filter { it.optString("type") == "text" }.joinToString("") { it.optString("text") }
  if (json && said.contains('{')) said = said.substring(said.indexOf('{'), maxOf(said.lastIndexOf('}') + 1, said.indexOf('{') + 1))
  val calls = all.filter { it.optString("type") == "tool_use" }.map {
    JSONObject().put("id", it.getString("id")).put("type", "function")
      .put("function", JSONObject().put("name", it.getString("name")).put("arguments", (it.optJSONObject("input") ?: JSONObject()).toString()))
  }
  return JSONObject().put("role", "assistant").put("content", said).put(RAW, content).apply { if (calls.isNotEmpty()) put("tool_calls", JSONArray(calls)) }
}
