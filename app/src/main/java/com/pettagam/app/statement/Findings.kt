package com.pettagam.app.statement

import com.pettagam.app.db.Db
import com.pettagam.app.db.dbl
import com.pettagam.app.db.getSetting
import com.pettagam.app.db.long
import com.pettagam.app.db.setSetting
import com.pettagam.app.db.str
import com.pettagam.app.lib.dayMonth
import com.pettagam.app.lib.moneyExact
import com.pettagam.app.lib.tidyName
import com.pettagam.app.sms.merchantKey
import kotlin.math.abs

// What's worth a second look on a statement. The AI (or the words on the line) only says what kind of fee a line is;
// every sum and comparison is made here, against the entries on this phone.

/** Each kind of fee: its name, and what can be done about it. */
private val FEES = linkedMapOf(
  "late" to ("Late payment fee" to "Ask your bank to reverse it, more so if you rarely pay late."),
  "interest" to ("Interest" to "On a card, paying the total due instead of the minimum avoids it."),
  "annual" to ("Annual or joining fee" to "Ask whether your yearly spending gets it waived."),
  "forex" to ("Foreign currency fee" to "Charged on payments abroad or in another currency. Some cards charge less."),
  "cash" to ("Cash withdrawal fee" to "Cash from a credit card also costs interest from the first day. Debit cards have a few free withdrawals a month."),
  "fuel" to ("Fuel surcharge" to "Many cards give it back. Check for the credit on this statement or the next."),
  "rent" to ("Rent or wallet fee" to "A bank transfer usually has no such fee."),
  "emi" to ("EMI fee or interest" to "Even a “no-cost” EMI can carry a processing fee."),
  "bank" to ("Bank account charge" to "For a low balance, SMS alerts, a debit card or a failed auto-debit. Ask your bank what it was for."),
  "gst" to ("GST on charges" to "It goes back too when the charge itself is reversed."),
  "other" to ("Other charge" to "Ask your bank what it was for."),
)
val FEE_KINDS: Set<String> = FEES.keys

private fun re(s: String) = Regex(s, RegexOption.IGNORE_CASE)
private val FEE_WORDS = listOf(
  "gst" to re("""^(?:\W*(?:igst|cgst|sgst|gst)\b)"""),
  "late" to re("""\blate (?:payment )?(?:fee|charge)"""),
  "interest" to re("""\bfinance charge|\binterest (?:charge|on|debit)|\bint\. ?(?:charge|coll)"""),
  "annual" to re("""\b(?:annual|renewal|joining|membership) fee"""),
  "forex" to re("""\b(?:foreign|fcy|forex|cross currency|dcc)\b.{0,20}\b(?:fee|mark-?up|charge)"""),
  "cash" to re("""\bcash (?:advance|withdrawal) (?:fee|charge)|\batm\b.{0,20}\b(?:fee|charge)"""),
  "fuel" to re("""\bfuel surcharge"""),
  "rent" to re("""\brent\b.{0,20}\b(?:fee|charge)"""),
  "emi" to re("""\bemi\b.{0,20}\b(?:interest|processing|fee)|\bprocessing fee"""),
  "bank" to re("""\b(?:min(?:imum)?|amb|non.?maint\w*)\b.{0,25}\b(?:bal\w*|charge)\w*.{0,15}\bch(?:ar)?ge?s?\b|\bsms (?:alert )?ch(?:ar)?ge?s?\b|\bdebit card.{0,15}(?:fee|charge)|\b(?:ach|ecs|nach|chq|cheque).{0,20}\b(?:return|bounce).{0,15}ch(?:ar)?ge?s?\b"""),
)
private val AUTO = re("""\bach d\b|\bnach\b|\becs\b|e-?mandate|\bauto-?pay\b|\bauto-?debit\b|standing instruction|\bme dc si\b""")

/** The kind of fee a line is, by the AI or by its words; null for an ordinary payment. */
internal fun feeOf(l: StatementLine) = l.fee ?: FEE_WORDS.firstOrNull { it.second.containsMatchIn(l.text) }?.first
/** Taken by itself: a subscription, a mandate. A card bill on auto-pay isn't one. */
private fun isAuto(l: StatementLine) = !l.credit && l.kind != "bill" && feeOf(l) == null && (l.auto ?: AUTO.containsMatchIn(l.text))

/** `key` names it, so one waved away stays away when the statement is read again. */
data class Finding(val key: String, /** "fee" | "double" | "price" | "new" */ val kind: String, val title: String, val amount: Double, val detail: String, val tip: String)

/** `fees`: what they came to, less what was given back. */
class Findings(val fees: Double, val items: List<Finding>)

class PastPay(val merchant: String, val amount: Double, val date: Long)

/** shortcut: smaller repeats (teas, bus tickets) are nearly always real; lower it if a real double charge slips by. */
private const val SMALL = 200.0
private const val DAY_MS = 86_400_000L

/** The same shop, or one name the start of the other ("netflix" ~ "netflix com"). */
private fun sameShop(a: String, b: String): Boolean {
  val (short, long) = if (a.length < b.length) a to b else b to a
  return short.isNotEmpty() && (short == long || (short.length >= 4 && long.startsWith("$short ")))
}

/** `past`: spending before the statement began, newest first. */
fun findings(s: Statement, past: List<PastPay>): Findings {
  val shop = s.lines.map { merchantKey(it.payee ?: payee(it.text)) }
  fun name(i: Int) = tidyName(s.lines[i].payee ?: payee(s.lines[i].text))
  fun key(kind: String, l: StatementLine) = "$kind|${dayMonth(l.date)}|${l.amount}|${merchantKey(l.text).take(60)}"
  val out = mutableListOf<Finding>()

  val fees = s.lines.filter { feeOf(it) != null }
  for ((kind, about) in FEES) {
    val of = fees.filter { feeOf(it) == kind && !it.credit }
    if (of.isEmpty()) continue
    val days = of.map { dayMonth(it.date, false) }.distinct()
    out += Finding(
      "fee|$kind|${s.card}|${s.last4}|${dayMonth(s.end)}", "fee", about.first, of.sumOf { it.amount },
      if (days.size > 3) "${of.size} times" else days.joinToString(", "), about.second,
    )
  }

  // The same shop and amount again within two days, unless one came back.
  val seen = mutableSetOf<Int>()
  s.lines.forEachIndexed { i, l ->
    if (i in seen || l.credit || l.amount < SMALL || l.kind == "cash" || isCashOut(l.text) || feeOf(l) != null) return@forEachIndexed
    val again = s.lines.indices.filter { k -> k > i && k !in seen && !s.lines[k].credit && s.lines[k].amount == l.amount && sameShop(shop[k], shop[i]) && abs(s.lines[k].date - l.date) <= 2 * DAY_MS }
    seen += again
    val back = s.lines.indices.count { k -> s.lines[k].credit && s.lines[k].amount == l.amount && sameShop(shop[k], shop[i]) }
    if (again.size <= back) return@forEachIndexed
    val days = (listOf(i) + again).map { dayMonth(s.lines[it].date, false) }.distinct().joinToString(", ")
    out += Finding(key("double", l), "double", "Charged ${again.size + 1} times: ${name(i)}", l.amount * (again.size - back), "${moneyExact(l.amount)} each · $days", "Fine if you paid more than once. If not, ask the shop first, then your bank.")
  }

  // With under a month of entries behind it, everything would look new.
  val known = past.lastOrNull()?.let { it.date <= s.start - 30 * DAY_MS } == true
  val told = mutableListOf<String>()
  s.lines.forEachIndexed { i, l ->
    if (!isAuto(l) || told.any { sameShop(it, shop[i]) }) return@forEachIndexed
    told += shop[i]
    val before = past.firstOrNull { sameShop(merchantKey(it.merchant), shop[i]) }
    val day = dayMonth(l.date, false)
    if (before == null) {
      if (known) out += Finding(key("new", l), "new", "New auto-debit: ${name(i)}", l.amount, day, "If you didn’t set this up or no longer want it, cancel the mandate in your bank or UPI app.")
    } else if (l.amount > before.amount * 1.05) { // a few percent is the exchange rate on foreign subscriptions
      out += Finding(key("price", l), "price", "${name(i)} went up", l.amount - before.amount, "${moneyExact(before.amount)} on ${dayMonth(before.date)}, now ${moneyExact(l.amount)} · $day", "Check whether the plan or its price changed.")
    }
  }
  return Findings(fees.sumOf { if (it.credit) -it.amount else it.amount }, out)
}

suspend fun findings(db: Db, s: Statement): Findings = findings(
  s,
  db.all("SELECT merchant, amount, date FROM transactions WHERE deleted = 0 AND type = 'expense' AND merchant IS NOT NULL AND date < ? AND date >= ? ORDER BY date DESC", listOf(s.start, s.start - 400 * DAY_MS))
    .map { PastPay(it.str("merchant")!!, it.dbl("amount") ?: 0.0, it.long("date") ?: 0) },
)

private const val DISMISSED = "statement.dismissed"
suspend fun dismissedFindings(db: Db): Set<String> = getSetting(db, DISMISSED)?.lines()?.toSet().orEmpty()
suspend fun dismissFinding(db: Db, key: String) = setSetting(db, DISMISSED, (dismissedFindings(db) + key).toList().takeLast(300).joinToString("\n"))
