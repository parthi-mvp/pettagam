package com.pettagam.app.ai

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ClaudeTest {
  private fun say(role: String, content: Any) = JSONObject().put("role", role).put("content", content)
  private fun body(vararg m: JSONObject) = JSONObject().put("messages", JSONArray(m.toList()))

  @Test fun onlyAnthropicIsClaude() {
    assertTrue(isClaude(CLAUDE_URL))
    for (u in listOf("https://api.openai.com/v1", "http://api.anthropic.com/v1", "https://anthropic.com.evil.example/v1", "https://evil.example/anthropic.com")) assertFalse(u, isClaude(u))
  }

  @Test fun requestIsTranslated() {
    val b = toClaude(
      body(say("system", "Be brief."), say("assistant", "left over from a trimmed chat"), say("user", "Hi"), say("assistant", "Hello"), say("user", "Food?"))
        .put("tools", toolSpecs(false)).put("tool_choice", "auto"),
      "claude-opus-5-5",
    )
    assertEquals("Be brief.", b.getString("system"))
    assertEquals(listOf("user", "assistant", "user"), b.getJSONArray("messages").mapObjects { it.getString("role") })
    assertEquals("auto", b.getJSONObject("tool_choice").getString("type"))
    val t = b.getJSONArray("tools").getJSONObject(0)
    assertEquals("query_money", t.getString("name"))
    assertEquals("object", t.getJSONObject("input_schema").getString("type"))
    assertFalse(t.has("function"))
    assertEquals("default", b.getString("fallbacks"))
    assertFalse("Haiku has no fallback", toClaude(body(say("user", "Hi")), "claude-haiku-5-5").has("fallbacks"))
    assertFalse(claudeHeaders("k", "claude-haiku-5-5").containsKey("anthropic-beta"))
  }

  @Test fun photoAndJson() {
    val photo = JSONArray().put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/jpeg;base64,QUJD")))
    val b = toClaude(body(say("user", photo)).put("response_format", JSONObject().put("type", "json_object")), "claude-sonnet-5-5")
    val src = b.getJSONArray("messages").getJSONObject(0).getJSONArray("content").getJSONObject(0).getJSONObject("source")
    assertEquals("image/jpeg|QUJD", src.getString("media_type") + "|" + src.getString("data"))
    assertFalse(b.has("response_format"))
    val r = JSONObject().put("stop_reason", "end_turn").put("content", JSONArray().put(JSONObject().put("type", "text").put("text", "```json\n{\"a\":1}\n```")))
    assertEquals("{\"a\":1}", fromClaude(r, json = true).getString("content"))
  }

  @Test fun refusalAndCutOffAreErrors() {
    for (why in listOf("refusal", "max_tokens")) assertThrows(Exception::class.java) { fromClaude(JSONObject().put("stop_reason", why).put("content", JSONArray())) }
  }

  /** Two lookups in one round: thinking goes back untouched, and both results in one message. */
  @Test fun lookupRoundTrip() = runBlocking {
    val thinking = JSONObject().put("type", "thinking").put("thinking", "").put("signature", "sig==")
    fun use(id: String, name: String) = JSONObject().put("type", "tool_use").put("id", id).put("name", name).put("input", JSONObject())
    val first = JSONObject().put("stop_reason", "tool_use").put("content", JSONArray().put(thinking).put(use("t1", "nope")).put(use("t2", "nope2")))
    val last = JSONObject().put("stop_reason", "end_turn").put("content", JSONArray().put(JSONObject().put("type", "text").put("text", "Done.")))
    val sent = mutableListOf<JSONObject>()
    val db = com.pettagam.app.db.Db.open(":memory:")
    val turn = talk(JSONArray().put(say("user", "Hi")), toolSpecs(false), Lookups(db, false, false), {}) { b ->
      sent += toClaude(b, "claude-opus-5-5")
      fromClaude(if (sent.size == 1) first else last)
    }
    assertEquals("Done.", turn.text)
    val m = sent[1].getJSONArray("messages")
    assertEquals(3, m.length())
    assertEquals(first.getJSONArray("content").toString(), m.getJSONObject(1).getJSONArray("content").toString())
    val results = m.getJSONObject(2).getJSONArray("content").mapObjects { it }
    assertEquals(listOf("t1", "t2"), results.map { it.getString("tool_use_id") })
    assertTrue(results.all { it.getString("type") == "tool_result" && it.getBoolean("is_error") })
    assertFalse("no app-only keys reach the API", sent[1].toString().contains("_claude") || m.getJSONObject(2).has("tools"))
  }
}
