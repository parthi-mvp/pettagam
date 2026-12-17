package com.pettagam.app.statement

import com.pettagam.app.catalog.BANKS
import com.pettagam.app.catalog.Bank
import com.pettagam.app.catalog.matchBank
import com.pettagam.app.catalog.networkFromText
import com.pettagam.app.db.Account
import com.pettagam.app.lib.calendarOf
import com.pettagam.app.lib.toInputDate
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Calendar

// What a statement says about its account, beyond the payments: enough to fill in the form for a new one. Read on this
// phone from the file's own words. Anything that isn't clearly there stays empty, and the person checks it before saving.

private const val MONTH = "jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec"
private val ANY_DAY = Regex("""\b(\d{1,2})[/-](\d{1,2})[/-](\d{4}|\d{2})\b|\b(\d{1,2})[ -]($MONTH)[a-z]*,?[ -]+(\d{4}|\d{2})\b|\b($MONTH)[a-z]*\.? (\d{1,2}),? (\d{4})\b""", RegexOption.IGNORE_CASE)
/** A figure with its commas or paise, and not part of a date or a card number. */
private val FIGURE = Regex("""(?<![\d/,.*-])(?:\d{1,3}(?:,\d{2,3})+(?:\.\d{2})?|\d{4,}\.\d{2})(?![\d/])""")
private val LIMIT = Regex("""(?<!available )credit limit""", RegexOption.IGNORE_CASE)
private val DUE = Regex("""due date|pay(?:ment)? by""", RegexOption.IGNORE_CASE)
private val ISSUERS = BANKS.filter { it.kind != "wallet" && it.kind != "lender" }

private fun days(text: String) = ANY_DAY.findAll(text).mapNotNull { m ->
  val g = m.groupValues
  val (d, mo, y) = when {
    g[1].isNotEmpty() -> Triple(g[1], g[2].toInt(), g[3])
    g[4].isNotEmpty() -> Triple(g[4], MONTH.split('|').indexOf(g[5].lowercase()) + 1, g[6])
    else -> Triple(g[8], MONTH.split('|').indexOf(g[7].lowercase()) + 1, g[9])
  }
  if (mo in 1..12 && d.toInt() in 1..31) day(d, "$mo", y) else null
}

private fun after(text: String, what: Regex, far: Int) = what.findAll(text).map { text.substring(it.range.last + 1, minOf(text.length, it.range.last + 1 + far)) }

/** The bank whose statement it is: never one that only appears in a payment. */
internal fun issuer(lines: List<String>): Bank? {
  val own = lines.filterNot(::isPaymentLine)
  val heading = lines.takeWhile { !isPaymentLine(it) }
  val named = Regex("""\b(?:bank|cards?)\b""", RegexOption.IGNORE_CASE)
  return ISSUERS.find { b -> Regex("(?<!\\w)${Regex.escape(b.domain)}\\b", RegexOption.IGNORE_CASE).let { r -> own.any(r::containsMatchIn) } }
    ?: (heading.filter(named::containsMatchIn) + own.filter { it.contains(".bank.in", true) }).firstNotNullOfOrNull { l -> matchBank(l)?.takeIf { it in ISSUERS } }
}

/** `dated`: the statement prints its own last day, so a card's statement day is known. */
internal fun Statement.withDetails(text: String, bank: Bank?, dated: Boolean): Statement {
  if (!card) return copy(bank = bank?.name)
  val due = after(text, DUE, 200).flatMap(::days).firstOrNull { it >= end && it < end + 60 * 86_400_000L }
  val limit = after(text, LIMIT, 250).flatMap { FIGURE.findAll(it) }.map { it.value.replace(",", "").toDouble() }.firstOrNull { it >= 1000 && it != closing && it != opening }
  return copy(
    bank = bank?.name, limit = limit, dueDay = due?.let(::dayOfMonth), billingDay = if (dated) dayOfMonth(end - 1) else null,
    network = networkFromText(text.lines().takeWhile { !isPaymentLine(it) }.joinToString("\n")),
  )
}

private fun dayOfMonth(ms: Long) = calendarOf(ms).get(Calendar.DAY_OF_MONTH)

/** What it stood at before the first line: printed, or worked back from the closing figure. */
internal fun Statement.startsAt(): Double? = opening ?: closing?.let { c -> BigDecimal.valueOf(c - lines.sumOf { if (it.credit != card) it.amount else -it.amount }).setScale(2, RoundingMode.HALF_UP).toDouble() }

/** Which account it's of: the same last digits, or the only one at that bank without any. */
fun accountFor(s: Statement, accounts: List<Account>): Account? =
  accounts.find { s.last4 != null && it.last4?.takeLast(4) == s.last4 }
    ?: accounts.filter { s.bank != null && matchBank(it.institution)?.name == s.bank }.singleOrNull()?.takeIf { s.last4 == null || it.last4.isNullOrEmpty() }

/** The new account form, filled in: it starts where the statement does, so adding its lines leads to its closing figure. */
fun newAccountParams(s: Statement): Array<Pair<String, String?>> {
  val from = s.startsAt()
  return arrayOf(
    "type" to if (s.card) "credit_card" else "bank",
    "name" to s.bank?.let { if (!s.card) it else if (it.endsWith("Card")) it else "$it card" },
    "institution" to s.bank, "last4" to s.last4,
    "opening" to from?.let { BigDecimal.valueOf(it).stripTrailingZeros().toPlainString() },
    // A card can print a swipe from just before its period; it's part of this bill, so it has to count.
    "since" to from?.let { toInputDate(minOf(s.start, s.lines.minOfOrNull { l -> midnight(l.date) } ?: s.start)) },
    "limit" to s.limit?.let { BigDecimal.valueOf(it).stripTrailingZeros().toPlainString() },
    "billingDay" to s.billingDay?.toString(), "dueDay" to s.dueDay?.toString(), "network" to s.network,
  )
}
