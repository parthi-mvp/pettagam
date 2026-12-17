package com.pettagam.app.statement

import com.pettagam.app.catalog.matchBank
import com.pettagam.app.lib.calendarOf
import com.pettagam.app.lib.localTime
import com.pettagam.app.lib.moneyExact
import java.util.Calendar
import kotlin.math.abs

// HDFC Bank statements (account PDF or "Delimited" CSV, credit card PDF) as text → lines. Pure Kotlin, so it runs in unit tests.

/** `credit`: money into the account, or off what the card owes. The rest is what the AI made of it, when it did the reading. */
data class StatementLine(
  val date: Long, val text: String, val amount: Double, val credit: Boolean, val payee: String? = null, val category: String? = null,
  /** "bill" (a card bill being paid) | "cash" (cash withdrawn) | "other"; null: the AI didn't read it. */
  val kind: String? = null,
  /** A fee: one of FEE_KINDS. */
  val fee: String? = null,
  /** Taken by itself: a subscription or a mandate. */
  val auto: Boolean? = null,
)

data class Statement(
  val card: Boolean,
  val last4: String?,
  val lines: List<StatementLine>,
  /** Balance at the end (accounts), or total due (cards). Null: the statement's own figure couldn't be found. */
  val closing: Double?,
  /** Local midnights, `end` exclusive. */
  val start: Long,
  val end: Long,
  /** Why the lines can't be trusted to be complete: they don't add up to the statement's own totals. */
  val problem: String?,
  /** Balance (or a card's dues) before the first line, when it's printed. */
  val opening: Double? = null,
  /** About the account itself, for adding it (see NewAccount.kt). Null: not found in the file. */
  val bank: String? = null, val limit: Double? = null, val billingDay: Int? = null, val dueDay: Int? = null, val network: String? = null,
)

class StatementError(message: String) : Exception(message)

private const val DAY = """(\d{2})/(\d{2})/(\d{4}|\d{2})"""
private const val AMT = """\d[\d,]*\.\d{2}"""
private val AMOUNT = Regex("(?<![\\d,.])-?$AMT(?!\\d)")
private val BANK_ROW = Regex("""^$DAY\s+(.*?)\s*$DAY((?:\s+-?$AMT){2,3})$""")
private val BANK_FURNITURE = Regex("""^(?:page no|date\s+narration|hdfc bank|statement|\*|opening balance|generated|this is a computer|contents of|account (?:branch|no|status)|from\s*:|state account|registered office)""", RegexOption.IGNORE_CASE)
private val CARD_ROW = Regex("""^$DAY\s*\|?\s*(?:(\d{2}):(\d{2})(?::\d{2})?)?\s+(.+?)\s+([+-]\s*)?(?:[C₹`]\s*)?($AMT)\s*(cr)?\W*l?$""", RegexOption.IGNORE_CASE)
private val CARD_SUMMARY = Regex("""opening balance|previous statement dues|previous balance""", RegexOption.IGNORE_CASE)
private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
private const val WORD_DAY = """(\d{1,2})\s+([A-Za-z]{3})[a-z]*,?\s+(\d{4})"""
private val CARD_PERIOD = Regex("""billing period\D{0,20}$WORD_DAY\s*(?:-|–|to)\s*$WORD_DAY""", RegexOption.IGNORE_CASE)
private val STATEMENT_DATE = Regex("""statement date\D{0,20}(?:$DAY|$WORD_DAY)""", RegexOption.IGNORE_CASE)

private fun num(s: String) = s.replace(",", "").toDouble()
private fun year(s: String) = s.toInt().let { if (it < 100) 2000 + it else it }
internal fun nextDay(ms: Long) = calendarOf(ms).let { localTime(it.get(Calendar.YEAR), it.get(Calendar.MONTH), it.get(Calendar.DAY_OF_MONTH) + 1) }
internal fun midnight(ms: Long) = calendarOf(ms).let { localTime(it.get(Calendar.YEAR), it.get(Calendar.MONTH), it.get(Calendar.DAY_OF_MONTH)) }
private fun wordDay(g: List<String>): Long? = MONTHS.indexOf(g[1].lowercase()).takeIf { it >= 0 }?.let { localTime(g[2].toInt(), it, g[0].toInt()) }

/** Midday: the statement gives only the day. */
internal fun day(d: String, m: String, y: String, h: Int = 12, min: Int = 0) = localTime(year(y), m.toInt() - 1, d.toInt(), h, min)

/** The text of a statement file. StatementError (in plain words) when it isn't one this can read. */
fun readStatement(text: String): Statement {
  val all = text.lines().map { it.replace(' ', ' ').trim() }.filter { it.isNotEmpty() }
  val header = all.indexOfFirst { it.contains("narration", true) && it.contains("closing balance", true) && it.contains(',') }
  if (header >= 0) return bankCsv(all.drop(header)).withDetails(text, matchBank("hdfc"), false)
  if (!text.contains("hdfc", true)) throw StatementError("Only HDFC Bank statements can be read for now.")
  val s = if (Regex("total dues|total amount due|minimum amount due", RegexOption.IGNORE_CASE).containsMatchIn(text)) cardPdf(all) else bankPdf(all)
  if (s.lines.isEmpty()) throw StatementError("No payments could be read in this file. It may be a scanned picture, or a layout Pettagam doesn’t know yet.")
  return s.withDetails(text, matchBank("hdfc"), s.card && (STATEMENT_DATE.containsMatchIn(text) || CARD_PERIOD.containsMatchIn(text)))
}

// ---- Bank account ----

/** A row as printed. `credit`: null when the file doesn't say which column the amount was in. */
internal class BankRow(val date: Long, var text: String, val amount: Double, val balance: Double, val credit: Boolean?, val ai: StatementLine? = null)

internal fun bankStatement(rows: List<BankRow>, opening: Double?, closing: Double?, last4: String?, period: Pair<Long, Long>?): Statement {
  var before = opening
  var breaks = 0
  val lines = rows.map { r ->
    val was = before
    before = r.balance
    // Which column it was in is lost in a PDF's text; the running balance tells, and proves that no row went missing.
    val credit = if (was != null && abs(abs(r.balance - was) - r.amount) < 0.01) r.balance > was else r.credit ?: CREDIT_WORDS.containsMatchIn(r.text)
    if (was != null && abs(was + (if (credit) r.amount else -r.amount) - r.balance) >= 0.01) breaks++
    r.ai?.copy(credit = credit) ?: StatementLine(r.date, r.text.trim(), r.amount, credit)
  }
  val end = rows.lastOrNull()?.balance
  val problem = when {
    breaks > 0 -> "The running balance jumps in $breaks place${if (breaks == 1) "" else "s"}, so some lines may not have been read."
    closing != null && end != null && abs(closing - end) >= 0.01 -> "The last line ends at ${moneyExact(end)}, but the statement closes at ${moneyExact(closing)}."
    else -> null
  }
  return Statement(
    false, last4, lines, closing ?: end,
    period?.first ?: rows.minOfOrNull { midnight(it.date) } ?: 0, period?.second ?: rows.maxOfOrNull { nextDay(it.date) } ?: 0, problem, opening,
  )
}

private val CREDIT_WORDS = Regex("""\bcr\b|interest paid|salary|refund|reversal""", RegexOption.IGNORE_CASE)

private fun bankPdf(all: List<String>): Statement {
  val rows = mutableListOf<BankRow>()
  var open = false // the lines under a row carry on its narration, until something else on the page
  for (l in all) {
    val m = BANK_ROW.find(l)
    if (m != null) {
      val g = m.groupValues
      val n = AMOUNT.findAll(g[8]).map { num(it.value) }.toList()
      // Withdrawal, deposit and balance when the empty column prints 0.00; otherwise one amount and the balance.
      val credit = if (n.size == 3) n[0] == 0.0 else null
      rows += BankRow(day(g[1], g[2], g[3]), g[4], if (n.size == 3) n[0] + n[1] else n[0], n.last(), credit)
      open = true
    } else if (BANK_FURNITURE.containsMatchIn(l)) open = false
    else if (open) rows.last().text += l
  }
  val at = all.indexOfLast { it.contains("opening balance", true) }
  val totals = if (at < 0) emptyList() else all.subList(at, minOf(at + 4, all.size)).flatMap { AMOUNT.findAll(it).map { a -> num(a.value) } }
  val text = all.joinToString("\n")
  val period = Regex("""from\s*:?\s*$DAY\s*to\s*:?\s*$DAY""", RegexOption.IGNORE_CASE).find(text)?.groupValues
    ?.let { midnight(day(it[1], it[2], it[3])) to nextDay(day(it[4], it[5], it[6])) }
  val last4 = accountDigits(text)
  return bankStatement(rows, totals.takeIf { it.size >= 4 }?.first(), totals.takeIf { it.size >= 4 }?.get(3), last4, period)
}

private fun bankCsv(all: List<String>): Statement {
  val head = cells(all[0]).map { it.lowercase() }
  val name = head.indexOfFirst { "narration" in it }
  fun col(word: String) = head.indexOfFirst { word in it }.also { if (it < 0) throw StatementError("This CSV isn’t laid out like HDFC’s: there’s no “$word” column.") }
  val debit = col("debit")
  val credit = col("credit")
  val balance = col("closing")
  val ref = head.indexOfFirst { "ref" in it }
  val rows = all.drop(1).mapNotNull { l ->
    val c = cells(l)
    val extra = c.size - head.size // HDFC doesn't quote narrations, so their own commas make extra cells
    val d = Regex("^$DAY$").find(c[0])?.groupValues ?: return@mapNotNull null
    if (extra < 0) throw StatementError("A line of this CSV is cut short: “${l.take(40)}”.")
    fun at(i: Int) = c[if (i > name) i + extra else i]
    fun amount(i: Int) = at(i).replace(",", "").toDoubleOrNull() ?: 0.0
    val out = amount(debit)
    val into = amount(credit)
    val closing = at(balance).replace(",", "").toDoubleOrNull() ?: throw StatementError("A line of this CSV has no balance: “${l.take(40)}”.")
    BankRow(day(d[1], d[2], d[3]), c.subList(name, name + extra + 1).joinToString(", ") + if (ref >= 0) " ${at(ref)}" else "", if (into > 0) into else out, closing, into > 0)
  }
  if (rows.isEmpty()) throw StatementError("There are no payments in this file.")
  val first = rows[0]
  return bankStatement(rows, first.balance - if (first.credit == true) first.amount else -first.amount, null, null, null)
}

private fun cells(l: String): List<String> {
  val out = mutableListOf(StringBuilder())
  var quoted = false
  for (ch in l) when {
    ch == '"' -> quoted = !quoted
    ch == ',' && !quoted -> out += StringBuilder()
    else -> out.last().append(ch)
  }
  return out.map { it.toString().trim() }
}

// ---- Credit card ----

private fun cardPdf(all: List<String>): Statement {
  val lines = all.mapNotNull { l ->
    // "01/12/2026 1,340.00 200.00" is the due date with the totals, not a purchase.
    val g = CARD_ROW.find(l)?.groupValues?.takeIf { it[6].any(Char::isLetter) } ?: return@mapNotNull null
    val date = if (g[4].isEmpty()) day(g[1], g[2], g[3]) else day(g[1], g[2], g[3], g[4].toInt(), g[5].toInt())
    // Reward points sit between the name and the amount.
    val text = g[6].replace(Regex("""\s+[+-]?\s*\d{1,5}$"""), "").trim()
    StatementLine(date, text, num(g[8]), g[7].isNotBlank() || g[9].isNotEmpty())
  }
  val text = all.joinToString("\n")
  // Previous due − payments + purchases + charges = total due: the five figures in that order, wherever the layout puts them.
  val sum = CARD_SUMMARY.findAll(text).firstNotNullOfOrNull { at ->
    val n = AMOUNT.findAll(text.substring(at.range.first, minOf(text.length, at.range.first + 700))).map { num(it.value) }.toList()
    n.windowed(5).firstOrNull { (a, b, c, d, e) -> b + c + d > 0 && abs(a - b + c + d - e) < 1.0 }
  }
  val spent = lines.filter { !it.credit }.sumOf { it.amount }
  val paid = lines.filter { it.credit }.sumOf { it.amount }
  val problem = when {
    sum == null -> "The statement’s own totals couldn’t be found, so there’s no way to tell whether every line was read."
    abs(sum[2] + sum[3] - spent) >= 1 -> "The lines read add up to ${moneyExact(spent)} of spending, but the statement says ${moneyExact(sum[2] + sum[3])}."
    abs(sum[1] - paid) >= 1 -> "The lines read add up to ${moneyExact(paid)} of payments and refunds, but the statement says ${moneyExact(sum[1])}."
    else -> null
  }
  val period = CARD_PERIOD.find(text)?.groupValues
  val made = STATEMENT_DATE.find(text)?.groupValues
  val last = period?.let { wordDay(it.subList(4, 7)) } ?: made?.let { if (it[1].isNotEmpty()) day(it[1], it[2], it[3]) else wordDay(it.subList(4, 7)) } ?: lines.maxOfOrNull { it.date } ?: 0
  return Statement(
    true, cardDigits(text), lines, sum?.get(4),
    period?.let { wordDay(it.subList(1, 4)) } ?: lines.minOfOrNull { midnight(it.date) } ?: 0, nextDay(last), problem, sum?.get(0),
  )
}

internal fun accountDigits(text: String) = Regex("""(?:account|a/c) (?:no|number)\.?\s*:?\s*[\dX*]+(\d{4})\b""", RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1)
internal fun cardDigits(text: String) = Regex("""(?:\d{4}|\d{6})[ -]?[\dX*]{2,8}[ -]?[X*]{2,4}[ -]?(\d{4})\b""", RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1)

// ---- What a line says ----

/** Cash taken out: HDFC's own ATMs (ATW), other banks' (NWD), abroad (EAW). */
fun isCashOut(text: String) = Regex("""^(?:ATW|NWD|EAW)-|cash w(?:ith)?d""", RegexOption.IGNORE_CASE).containsMatchIn(text)

/** On a card: the bill being paid, not a refund. */
fun isBillPayment(text: String) =
  Regex("""\bpayment\b|\bpymt\b|\bautopay\b|tele ?transfer|net ?banking|\b(?:imps|neft|rtgs)\b|\bbppy\b""", RegexOption.IGNORE_CASE).containsMatchIn(text) && !Regex("refund|reversal", RegexOption.IGNORE_CASE).containsMatchIn(text)

/** The shop or person in a line: "UPI-ZOMATO LTD-ZOMATO@HDFC-…" → "ZOMATO LTD". */
fun payee(text: String): String {
  val parts = text.split('-').map { it.trim() }
  val name = when {
    parts[0].equals("UPI", true) -> parts.getOrNull(1)
    Regex("^(?:NEFT|RTGS|IMPS|ACH)", RegexOption.IGNORE_CASE).containsMatchIn(parts[0]) ->
      parts.drop(1).firstOrNull { p -> p.any { it.isLetter() } && !Regex("^[A-Z]{4}0?[A-Z0-9]{0,6}\\d[A-Z0-9]*$").matches(p) && p.length > 2 }
    else -> text.replace(Regex("""^(?:POS|ME DC SI)\s+[\dX*]+\s+""", RegexOption.IGNORE_CASE), "")
  }
  return (name?.ifEmpty { null } ?: text).replace(Regex("""\s*\(ref#.*""", RegexOption.IGNORE_CASE), "").replace(Regex("""\s+0*\d{6,}$"""), "").take(60).trim()
}
