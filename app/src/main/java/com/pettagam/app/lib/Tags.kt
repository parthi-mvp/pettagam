package com.pettagam.app.lib

import org.json.JSONArray
import org.json.JSONTokener

// Tags: optional labels that cut across categories ("Goa trip", "Reimbursable").
// A transaction has one category but any number of tags, stored as a JSON array in transactions.tags.

/** Offered before the user has tags of their own: the common cross-category questions. */
val STARTER_TAGS = listOf("Reimbursable", "Business", "Tax saving", "Shared")

private const val MAX_LEN = 30
private val SPACES = Regex("\\s+")
private val HASHES = Regex("^#+\\s*")

/** "  goa   trip " → "goa trip"; null when nothing is left. */
fun cleanTag(raw: String): String? {
  val t = raw.replace(SPACES, " ").trim().replace(HASHES, "").take(MAX_LEN).trim()
  return t.ifEmpty { null }
}

private fun same(a: String, b: String) = a.lowercase() == b.lowercase()

/** Column text → tags. Tolerates null and garbage (a bad row must not break a screen). */
fun parseTags(text: String?): List<String> {
  if (text.isNullOrEmpty()) return emptyList()
  return try {
    val tk = JSONTokener(text)
    val v = tk.nextValue()
    if (v !is JSONArray || tk.nextClean() != 0.toChar()) return emptyList()
    (0 until v.length()).mapNotNull { (v.opt(it) as? String)?.takeIf { s -> s.trim().isNotEmpty() } }
  } catch (e: Exception) {
    emptyList()
  }
}

/** Tags → column text, cleaned and without case-insensitive duplicates; null when empty. */
fun tagsColumn(tags: List<String>): String? {
  val out = mutableListOf<String>()
  for (raw in tags) {
    val t = cleanTag(raw)
    if (t != null && out.none { same(it, t) }) out += t
  }
  return if (out.isNotEmpty()) JSONArray(out).toString() else null
}

fun hasTag(tags: List<String>, tag: String) = tags.any { same(it, tag) }

/** Add if missing, remove if present (the chip toggle). */
fun toggleTag(tags: List<String>, tag: String) = if (hasTag(tags, tag)) tags.filter { !same(it, tag) } else tags + tag

/** Rename (to = new name) or remove (to = null) one tag in a list; merges if the new name is already there. */
fun replaceTag(tags: List<String>, from: String, to: String?): List<String> {
  val kept = tags.filter { !same(it, from) }
  return if (!to.isNullOrEmpty() && kept.size < tags.size && !hasTag(kept, to)) kept + to else kept
}

// Message wording → a starter tag. Checked against the SMS body, merchant, note and category name.
private val RULES: List<Pair<Regex, String>> = listOf(
  Regex("""\b(?:lic|life insurance|term (?:plan|insurance)|health insurance|mediclaim|ppf|elss|nps|sukanya|ssy|80c|80d|tax ?saver)\b""", RegexOption.IGNORE_CASE) to "Tax saving",
  Regex("reimburs|expense claim", RegexOption.IGNORE_CASE) to "Reimbursable",
  Regex("""\bgst(?:in)?\b|tax invoice""", RegexOption.IGNORE_CASE) to "Business",
  Regex("""splitwise|\bsplit\b""", RegexOption.IGNORE_CASE) to "Shared",
)

/** Starter tags the wording of a message or entry points to ("LIC premium" → Tax saving). */
fun ruleTags(text: String) = RULES.filter { it.first.containsMatchIn(text) }.map { it.second }

/** History first (it knows your own tags), then wording rules; no duplicates, nothing already picked. */
fun mergeHints(history: List<String>, rules: List<String>, picked: List<String>, max: Int = 4): List<String> {
  val out = mutableListOf<String>()
  for (t in history + rules) if (!hasTag(out, t) && !hasTag(picked, t)) out += t
  return out.take(max)
}

/** Edit distance (insert, delete, swap a letter). Small strings only. */
private fun distance(a: String, b: String): Int {
  val prev = IntArray(b.length + 1) { it }
  for (i in 1..a.length) {
    var diag = prev[0]
    prev[0] = i
    for (j in 1..b.length) {
      val tmp = prev[j]
      prev[j] = minOf(prev[j] + 1, prev[j - 1] + 1, diag + if (a[i - 1] == b[j - 1]) 0 else 1)
      diag = tmp
    }
  }
  return prev[b.length]
}

/** Typos forgiven for a typed length: none for short words, one from 4 letters, two from 8. */
private fun slack(n: Int) = if (n >= 8) 2 else if (n >= 4) 1 else 0

/**
 * Tags matching what's being typed, best first: starts with it, then a word starts with it, then
 * contains it, then a near miss ("goa trp" → "Goa trip"). Others are left out.
 */
fun rankTagMatches(query: String, tags: List<String>): List<String> {
  val q = query.trim().lowercase()
  if (q.isEmpty()) return tags
  return tags.mapIndexedNotNull { i, tag ->
    val t = tag.lowercase()
    val score = when {
      t.startsWith(q) -> 0
      t.split(SPACES).any { it.startsWith(q) } -> 1
      t.contains(q) -> 2
      distance(q, t.take(q.length + 1)) <= slack(q.length) || distance(q, t) <= slack(q.length) -> 3
      else -> -1
    }
    if (score >= 0) Triple(tag, score, i) else null
  }.sortedWith(compareBy({ it.second }, { it.third })).map { it.first }
}

/** An existing tag that a new one is really a copy of: same letters in another case, or a near miss. */
fun closeTag(input: String, tags: List<String>): String? {
  val q = input.trim().lowercase()
  if (q.isEmpty()) return null
  tags.find { it.lowercase() == q }?.let { return it }
  var best: String? = null
  var bestD = slack(q.length) + 1
  for (t in tags) {
    val d = distance(q, t.lowercase())
    if (d < bestD) { best = t; bestD = d }
  }
  return best
}
