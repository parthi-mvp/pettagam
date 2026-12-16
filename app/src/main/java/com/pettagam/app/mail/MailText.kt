package com.pettagam.app.mail

import com.pettagam.app.sms.jsRegex
import com.pettagam.app.sms.collapse
import com.pettagam.app.sms.MANDATE_SET_UP
import com.pettagam.app.sms.CREDIT_WORDS
import com.pettagam.app.sms.DEBIT_WORDS
import com.pettagam.app.sms.SKIP
import com.pettagam.app.sms.amountRe
import com.pettagam.app.sms.findLast4
import org.json.JSONObject
import java.util.Base64

// A bank's email down to the sentence that matters, in the words the SMS rules know. Pure Kotlin, so it runs in unit tests.

data class Mail(val id: String, val from: String, val subject: String, val date: Long, val text: String)

private val ADDRESS = Regex("<([^<>]+)>\\s*$")

/** A Gmail API message (format=full) as plain text. Null when Gmail says the sender's address is forged. */
fun mailOf(o: JSONObject): Mail? {
  val payload = o.getJSONObject("payload")
  val headers = payload.optJSONArray("headers")
  fun header(name: String) = (0 until (headers?.length() ?: 0)).map { headers!!.getJSONObject(it) }
    .firstOrNull { it.getString("name").equals(name, true) }?.getString("value") ?: ""
  // The first Authentication-Results is Gmail's own verdict.
  if (header("Authentication-Results").contains("dmarc=fail", true)) return null
  val from = header("From").let { f -> ADDRESS.find(f)?.groupValues?.get(1) ?: f }.trim()
  val plain = StringBuilder()
  val html = StringBuilder()
  fun walk(p: JSONObject) {
    val data = p.optJSONObject("body")?.optString("data").orEmpty()
    if (data.isNotEmpty()) {
      val text = String(Base64.getUrlDecoder().decode(data.trimEnd('=')), Charsets.UTF_8)
      when (p.optString("mimeType")) {
        "text/plain" -> plain.append(text).append('\n')
        "text/html" -> html.append(text).append('\n')
      }
    }
    val parts = p.optJSONArray("parts") ?: return
    for (i in 0 until parts.length()) walk(parts.getJSONObject(i))
  }
  walk(payload)
  // Some banks' plain part only says "view this in a browser": use it only when it has the money in it.
  val text = if (amountRe.containsMatchIn(plain)) plain.toString() else htmlToText(html.toString()).ifBlank { plain.toString() }
  return Mail(o.getString("id"), from, header("Subject"), o.getString("internalDate").toLong(), text)
}

private val DROP = Regex("<(style|script|head|title)\\b.*?</\\1\\s*>|<!--.*?-->", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
private val LINE_TAGS = Regex("</?(?:p|div|tr|table|li|ul|ol|h[1-6]|br)\\b[^>]*>", RegexOption.IGNORE_CASE)
private val TAGS = Regex("<[^>]+>")
private val ENTITY = Regex("&(#x?[0-9a-f]+|[a-z]+);", RegexOption.IGNORE_CASE)
private val NAMED = mapOf("nbsp" to " ", "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "rsquo" to "’", "ndash" to "–", "zwnj" to "")

fun htmlToText(html: String): String = html.replace(DROP, " ").replace(Regex("\\s+"), " ").replace(LINE_TAGS, "\n").replace(TAGS, " ")
  .replace(ENTITY) { m ->
    val e = m.groupValues[1]
    if (!e.startsWith("#")) NAMED[e.lowercase()] ?: " "
    else (if (e[1] in "xX") e.drop(2).toIntOrNull(16) else e.drop(1).toIntOrNull())?.takeIf { Character.isValidCodePoint(it) }?.let { String(Character.toChars(it)) } ?: " "
  }

// Full stops that don't end a sentence: "Rs. 500", "A/c no. XX1234".
private val SENTENCE = Regex("(?<!\\b(?:Rs|No|Ref|Mr|Ms|Dr|Ltd|A/c|Acct|Txn|INR)\\.)(?<=[.!?])\\s+(?=[A-Z₹])", RegexOption.IGNORE_CASE)

/** How banks word it in email → how they word it in SMS. */
private val WORDING = listOf(
  // "This is to inform you that Rs…" would name the shop "inform you that Rs".
  Regex("\\b(?:this is |we (?:wish|would like|are writing) )?to (?:inform|notify|update) you (?:that|about|of)\\b[\\s,:]*", RegexOption.IGNORE_CASE) to "",
  Regex("\\bhas been used for (?:a |an )?(?:transaction|purchase|payment) of\\b", RegexOption.IGNORE_CASE) to "spent",
  Regex("\\bthank you for using\\b", RegexOption.IGNORE_CASE) to "spent using",
  Regex("\\btransaction amount\\b\\s*:?", RegexOption.IGNORE_CASE) to "spent",
  Regex("\\b(?:merchant name|info)\\b\\s*:", RegexOption.IGNORE_CASE) to " at",
  Regex("\\bending in\\b", RegexOption.IGNORE_CASE) to "ending",
  // "to VPA swiggy@ybl SWIGGY LTD on": the name says more than the address.
  Regex("\\b(?i:vpa)\\s+\\S+@\\S+\\s+(?=[A-Z][A-Za-z])") to "VPA ",
)

private fun moves(s: String) = amountRe.containsMatchIn(s) && (DEBIT_WORDS.containsMatchIn(s) || CREDIT_WORDS.containsMatchIn(s))

private val MANDATE = jsRegex(MANDATE_SET_UP, "i")

/** The whole email is about setting up auto-pay: its amounts ("current", "maximum") aren't payments. */
private fun isMandateSetUp(text: String) = MANDATE.containsMatchIn(collapse(text))

/** A monthly statement, not one payment. */
fun isStatement(subject: String) = Regex("\\be?-?statement\\b", RegexOption.IGNORE_CASE).containsMatchIn(subject)

/**
 * The part of the email that says what moved: the first sentence with an amount and a "debited / spent / credited"
 * word, plus the lines after it that name the shop, card or reference. Without the rest, a footer about offers or
 * OTP safety would make the rules throw the whole email away. Null: not about a payment.
 */
fun paymentText(subject: String, text: String): String? {
  if (isStatement(subject) || isMandateSetUp(text) || SKIP.any { it.containsMatchIn(subject) }) return null
  val parts = text.split('\n').flatMap { it.trim().split(SENTENCE) }
    .map { p -> WORDING.fold(p.replace(Regex("\\s+"), " ").trim()) { s, (re, to) -> s.replace(re, to) }.trim() }.filter { it.isNotEmpty() }
  val at = parts.indexOfFirst { p -> moves(p) && SKIP.none { it.containsMatchIn(p) } }
  if (at < 0) return null
  var out = parts[at]
  // Table rows ("Merchant Name", "Card No.") and "Info:" / reference lines follow the amount.
  for (next in parts.drop(at + 1).take(5)) {
    if (amountRe.containsMatchIn(next) || SKIP.any { it.containsMatchIn(next) }) break
    val useful = next.startsWith("at ") || Regex("(?<![0-9])[0-9]{12}(?![0-9])").containsMatchIn(next) || (findLast4(out).last4 == null && findLast4(next).last4 != null)
    if (useful) out = "${out.trimEnd('.')}; $next" // ";" ends a name for the rules, so a row doesn't run into the next
  }
  // "Your account ending 1234:" can come just before.
  if (findLast4(out).last4 == null && at > 0 && findLast4(parts[at - 1]).last4 != null) out = "${parts[at - 1]} $out"
  return out
}

/** Has an amount and a money word somewhere: worth telling the person about when the rules couldn't read it. */
fun looksLikePayment(m: Mail) = !isStatement(m.subject) && !isMandateSetUp(m.text) && SKIP.none { it.containsMatchIn(m.subject) } && m.text.split('\n').any(::moves)
