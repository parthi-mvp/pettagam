package com.pettagam.app.ai

// Validates what the AI model returns. Pure (org.json only) so it runs in JVM tests.

import com.pettagam.app.sms.jsRegex
import com.pettagam.app.statement.FEE_KINDS
import com.pettagam.app.sms.jsTrim
import com.pettagam.app.sms.toNumber
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener

/** type: "expense" | "income" */
data class AiSmsItem(val i: Int, val type: String, val amount: Double, val merchant: String?, val category: String?)

private val FENCES = jsRegex("""^\s*```(?:json)?\s*|\s*```\s*$""")

/** Parse a JSON reply, tolerating ```json fences some models add. Throws on garbage. Null for JSON null. */
fun readJson(text: String): Any? {
  val src = text.replace(FENCES, "")
  val t = JSONTokener(src)
  val v = t.nextValue()
  // org.json is lenient; JSON.parse isn't: no unquoted words, nothing after the value.
  if (t.nextClean() != 0.toChar() || (v is String && !jsTrim(src).startsWith("\""))) throw JSONException("Not JSON")
  return if (v == JSONObject.NULL) null else v
}

/** Map the model's category answer onto an exact name from `names`, or null. */
fun matchName(answer: Any?, names: List<String>): String? {
  if (answer !is String) return null
  val a = jsTrim(answer).lowercase()
  return names.find { it.lowercase() == a }
}

/** JS Number.isInteger on a JSON value. */
private fun intOf(v: Any?): Int? = when (v) {
  is Int -> v
  is Long -> if (v in Int.MIN_VALUE..Int.MAX_VALUE) v.toInt() else null
  is Double -> if (v.isFinite() && v == Math.floor(v) && v in Int.MIN_VALUE.toDouble()..Int.MAX_VALUE.toDouble()) v.toInt() else null
  is Number -> intOf(v.toDouble())
  else -> null
}

/** A number, or a string like "1,250.00" (as the TS: Number(s.replace(/,/g, ''))). Null for anything else. */
private fun amountOf(v: Any?): Double? = when (v) {
  is String -> toNumber(v)
  is Number -> v.toDouble()
  else -> null
}

private fun JSONArray.items() = (0 until length()).map { opt(it).let { v -> if (v == JSONObject.NULL) null else v } }
private fun JSONObject.get2(k: String): Any? = opt(k).let { if (it == JSONObject.NULL) null else it }

/** Keep only well-formed items for indexes 0..count-1; the model's output is untrusted. */
fun readAiSms(text: String, count: Int, categories: List<Cat>): List<AiSmsItem> {
  val items = (readJson(text) as? JSONObject)?.get2("items") as? JSONArray ?: return emptyList()
  val out = mutableListOf<AiSmsItem>()
  val seen = mutableSetOf<Int>()
  for (raw in items.items()) {
    val it = raw as? JSONObject
    val i = intOf(it?.get2("i"))
    val amount = amountOf(it?.get2("amount"))
    if (it == null || i == null || i < 0 || i >= count || i in seen) continue
    val type = it.get2("type")
    if (type != "expense" && type != "income") continue
    if (amount == null || !amount.isFinite() || amount <= 0) continue
    seen += i
    val m = it.get2("merchant")
    val merchant = if (m is String && jsTrim(m).isNotEmpty()) jsTrim(m).take(40) else null
    val names = categories.filter { c -> c.kind == type }.map { c -> c.name }
    out += AiSmsItem(i, type as String, amount, merchant, matchName(it.get2("category"), names))
  }
  return out
}

/** One payment the AI found on a statement: the line it starts on, and the balance printed after it. `kind`: "bill" | "cash" | "other". */
data class AiStatementRow(val line: Int, val y: Int, val m: Int, val d: Int, val payee: String?, val amount: Double, val credit: Boolean, val balance: Double?, val category: String?, val kind: String, val fee: String?, val auto: Boolean)

/** What the AI read in one part of a statement. The figures are the statement's own totals, where this part has them. */
class AiStatementPart(val rows: List<AiStatementRow>, val card: Boolean?, val opening: Double?, val closing: Double?, val start: Triple<Int, Int, Int>?, val end: Triple<Int, Int, Int>?, /** Rows that made no sense. */ val bad: Int)

private fun ymd(v: Any?) = (v as? String)?.let { YMD.find(jsTrim(it)) }?.groupValues?.let { Triple(it[1].toInt(), it[2].toInt(), it[3].toInt()) }?.takeIf { it.second in 1..12 && it.third in 1..31 }

/** Throws when the reply isn't a statement at all: a part that silently came back empty would lose payments. */
fun readAiStatement(text: String, lines: IntRange, categories: List<Cat>): AiStatementPart {
  val j = readJson(text) as? JSONObject
  val items = j?.get2("rows") as? JSONArray ?: throw JSONException("The AI’s answer wasn’t a statement")
  var bad = 0
  val rows = items.items().mapNotNull { raw ->
    val o = raw as? JSONObject
    val line = intOf(o?.get2("l"))
    val day = ymd(o?.get2("d"))
    val amount = amountOf(o?.get2("a"))
    val credit = o?.get2("c") as? Boolean
    if (line != null && line !in lines) return@mapNotNull null // the next part's: it reads that one itself
    if (line == null || day == null || amount == null || !amount.isFinite() || amount <= 0 || credit == null) { bad++; return@mapNotNull null }
    val kind = (o.get2("t") as? String)?.takeIf { it == "bill" || it == "cash" } ?: "other"
    AiStatementRow(
      line, day.first, day.second, day.third, str(o.get2("p"), 40), amount, credit, amountOf(o.get2("b"))?.takeIf { it.isFinite() },
      matchName(o.get2("k"), categories.filter { it.kind == if (credit) "income" else "expense" }.map { it.name }), kind,
      (o.get2("f") as? String)?.takeIf { it in FEE_KINDS }, o.get2("r") == true,
    )
  }
  fun figure(k: String) = amountOf(j.get2(k))?.takeIf { it.isFinite() }
  return AiStatementPart(rows, when (j.get2("kind")) { "card" -> true; "account" -> false; else -> null }, figure("opening"), figure("closing"), ymd(j.get2("start")), ymd(j.get2("end")), bad)
}

data class AiDraft(
  /** "expense" | "income" | "transfer" */
  val type: String,
  val amount: Double?,
  val account: String?,
  val toAccount: String?,
  val category: String?,
  val merchant: String?,
  val note: String?,
  /** DD/MM/YYYY, the form's input format */
  val date: String?,
)

private fun str(v: Any?, max: Int) = if (v is String && jsTrim(v).isNotEmpty()) jsTrim(v).take(max) else null

private val YMD = jsRegex("""^(\d{4})-(\d{2})-(\d{2})$""")

/** A transaction the user described in words, checked against their own accounts and categories. */
fun readAiDraft(text: String, accounts: List<String>, categories: List<Cat>): AiDraft {
  val j = readJson(text) as? JSONObject ?: JSONObject()
  val t = j.get2("type")
  val type = if (t == "income" || t == "transfer") t as String else "expense"
  val amount = amountOf(j.get2("amount"))
  val d = (j.get2("date") as? String)?.let { YMD.find(it) }
  val kind = if (type == "income") "income" else "expense"
  return AiDraft(
    type = type,
    amount = if (amount != null && amount.isFinite() && amount > 0) amount else null,
    account = matchName(j.get2("account"), accounts),
    toAccount = if (type == "transfer") matchName(j.get2("to_account"), accounts) else null,
    category = if (type == "transfer") null else matchName(j.get2("category"), categories.filter { it.kind == kind }.map { it.name }),
    merchant = str(j.get2("merchant"), 40),
    note = str(j.get2("note"), 200),
    date = d?.let { "${it.groupValues[3]}/${it.groupValues[2]}/${it.groupValues[1]}" },
  )
}

/** {"items":[{"i":0,"value":"…"}]} → index → value, keeping only in-range, non-empty strings. */
fun readAiPicks(text: String, count: Int): Map<Int, String> {
  val items = (readJson(text) as? JSONObject)?.get2("items") as? JSONArray
  val out = linkedMapOf<Int, String>()
  if (items == null) return out
  for (raw in items.items()) {
    val it = raw as? JSONObject ?: continue
    val v = str(it.get2("value"), 40)
    val i = intOf(it.get2("i"))
    if (i != null && i >= 0 && i < count && v != null && i !in out) out[i] = v
  }
  return out
}

data class ReadAiSuggestion(val category: String?, val tags: List<String>)

private val HASHES = jsRegex("""^#+\s*""")

/**
 * {"category": …, "tags": […], "new_tag": …} → an exact category name (or null) and up to 3 tags from
 * the user's list, plus at most one new tag the AI proposed (short, not a category name). Untrusted input.
 */
fun readAiSuggestion(text: String, categories: List<String>, tags: List<String>): ReadAiSuggestion {
  val j = readJson(text) as? JSONObject ?: JSONObject()
  val picked = mutableListOf<String>()
  for (t in (j.get2("tags") as? JSONArray)?.items() ?: emptyList()) {
    val name = matchName(t, tags)
    if (name != null && name !in picked) picked += name
  }
  val fresh = str(j.get2("new_tag"), 30)?.replaceFirst(HASHES, "")
  if (fresh != null && fresh.length >= 2 && matchName(fresh, categories) == null) picked += matchName(fresh, tags) ?: fresh
  return ReadAiSuggestion(matchName(j.get2("category"), categories), picked.distinct().take(3))
}
