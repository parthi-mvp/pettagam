package com.pettagam.app.ai

import com.pettagam.app.App
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One lookup's result, drawn by the app under the answer (components/AnswerCards.kt). kind: the lookup's name (ai/Tools.kt). */
data class AnswerCard(val kind: String, val title: String, val data: JSONObject)

/** role: "user" | "assistant". An assistant turn may carry cards, a report, entries to save, and questions to ask next. */
data class ChatTurn(val role: String, val text: String, val report: Report? = null, val cards: List<AnswerCard> = emptyList(), val next: List<String> = emptyList(), val drafts: List<EntryDraft> = emptyList(),
  /** A question's files: their names are kept with the chat, the files themselves only until it's closed. */
  val files: List<String> = emptyList(), val attached: List<Attachment> = emptyList(),
  /** The files are a statement: offer the statement reader, which adds the account and every payment. */
  val statement: Boolean = false,
)
data class Chat(val id: String, val title: String, val updatedAt: Long, val turns: List<ChatTurn>)

/** Chats with the assistant: one private file each, on this phone only (never in a backup or Drive). */
object ChatStore {
  private val dir get() = File(App.ctx.filesDir, "ai-chats")
  private fun file(id: String) = File(dir, "${id.filter { it.isLetterOrDigit() || it == '-' }}.json")

  /** Newest first. Unreadable files are skipped. */
  suspend fun list(): List<Chat> = withContext(Dispatchers.IO) {
    dir.listFiles { f -> f.name.endsWith(".json") }.orEmpty().mapNotNull { read(it) }.sortedByDescending { it.updatedAt }
  }

  suspend fun load(id: String): Chat? = withContext(Dispatchers.IO) { read(file(id)) }

  suspend fun save(c: Chat) = withContext(Dispatchers.IO) {
    dir.mkdirs()
    val j = JSONObject().put("id", c.id).put("title", c.title).put("updatedAt", c.updatedAt).put(
      "turns", JSONArray(c.turns.map { JSONObject().put("role", it.role).put("text", it.text).putOpt("report", it.report?.toJson())
        .put("cards", JSONArray(it.cards.map { c -> JSONObject().put("kind", c.kind).put("title", c.title).put("data", c.data) })).put("next", JSONArray(it.next)).put("drafts", JSONArray(it.drafts.map { d -> d.toJson() })).put("files", JSONArray(it.files)).put("statement", it.statement) }),
    )
    // Write beside, then swap: a crash midway never leaves half a chat.
    val tmp = File(dir, "${c.id}.tmp")
    tmp.writeText(j.toString())
    tmp.renameTo(file(c.id))
    Unit
  }

  suspend fun delete(id: String) = withContext(Dispatchers.IO) { file(id).delete(); Unit }
  suspend fun clear() = withContext(Dispatchers.IO) { dir.listFiles().orEmpty().forEach { it.delete() } }

  private fun read(f: File): Chat? = runCatching {
    val j = JSONObject(f.readText())
    Chat(j.getString("id"), j.optString("title"), j.optLong("updatedAt"), j.optJSONArray("turns").mapObjects { t ->
      ChatTurn(
        t.optString("role"), t.optString("text"), t.optJSONObject("report")?.let(::reportOf),
        t.optJSONArray("cards").mapObjects { c -> AnswerCard(c.optString("kind"), c.optString("title"), c.optJSONObject("data") ?: JSONObject()) }, t.optJSONArray("next").strings(), t.optJSONArray("drafts").mapObjects(::draftOf),
        t.optJSONArray("files").strings(), statement = t.optBoolean("statement"),
      )
    })
  }.getOrNull()
}
