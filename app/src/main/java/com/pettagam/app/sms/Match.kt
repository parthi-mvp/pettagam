package com.pettagam.app.sms

import com.pettagam.app.lib.toInputDate
import com.pettagam.app.db.Account
import com.pettagam.app.db.isCardLike
import kotlin.math.abs

/** The account an alert is about: its account digits, or a bank account's debit card digits. */
fun matchAccount(accounts: List<Account>, p: SmsDigits): Account? {
  if (p.last4.isNullOrEmpty()) return null
  val matches = accounts.filter { it.last4?.takeLast(4) == p.last4 || it.cardLast4 == p.last4 }
  if (matches.size <= 1) return matches.firstOrNull()
  // ATM cash comes out of the bank account, even when a credit card shares the digits.
  if (p.atm) return matches.find { !isCardLike(it.type) } ?: matches[0]
  // Otherwise prefer the instrument the SMS mentions.
  return matches.find { (p.instrument == "card") == isCardLike(it.type) } ?: matches[0]
}

private val NON_ALNUM = Regex("[^a-z0-9]+")

/** "ANTHROPIC* CLAUDE SUB" → "anthropic claude sub": case and punctuation don't count. */
fun merchantKey(m: String) = jsTrim(m.lowercase().replace(NON_ALNUM, " "))

/** kind: "expense" | "income" */
data class PastCategory(val merchant: String, val categoryId: String, val kind: String)

/**
 * The category you last gave this merchant, from `history` (newest first), for the same kind.
 * Names match exactly, or when one is the start of the other at a word break ("anthropic" ~
 * "anthropic claude sub"), but only if the shorter one has 4+ letters, so "Sri" can't match every "Sri …" shop.
 */
fun learnedCategory(history: List<PastCategory>, merchant: String?, kind: String): String? {
  if (merchant.isNullOrEmpty()) return null
  val key = merchantKey(merchant)
  if (key.length < 2) return null
  var prefix: String? = null
  for (h in history) {
    if (h.kind != kind) continue
    val k = merchantKey(h.merchant)
    if (k == key) return h.categoryId
    val (short, long) = if (k.length < key.length) k to key else key to k
    if (prefix == null && short.length >= 4 && long.startsWith("$short ")) prefix = h.categoryId
  }
  return prefix
}

private val SPACES = Regex("\\s+")

/**
 * Where a card bill was most likely paid from: a bank account at the card's own bank, else the first
 * bank account. The review card shows it; the user can deselect. Null when there's no bank account.
 */
fun paymentSource(accounts: List<Account>, card: Account): Account? {
  val banks = accounts.filter { it.type == "bank" || it.type == "overdraft" }
  fun bankWord(a: Account) = a.institution?.trim()?.lowercase()?.split(SPACES)?.get(0) ?: ""
  return banks.find { bankWord(it) != "" && bankWord(it) == bankWord(card) } ?: banks.firstOrNull()
}

data class SeenPayment(val amount: Double, val date: Long)

/** Banks often send two alerts for one card payment (on paying, and when it posts): same amount within 3 days. */
const val PAYMENT_TWIN_MS = 3 * 86_400_000L

fun isPaymentTwin(seen: List<SeenPayment>, amount: Double, date: Long) =
  seen.any { abs(it.amount - amount) < 0.005 && abs(it.date - date) <= PAYMENT_TWIN_MS }

/**
 * An entry an email or SMS may also be about. `used`: it already has its alert from this channel (or came from it), so
 * only proof that it's the very same payment makes another alert its twin.
 */
class KnownEntry(val type: String, val accountId: String?, val toAccountId: String?, val amount: Double, val date: Long, val typed: Boolean, note: String?, var used: Boolean = false) {
  val marks = paymentMarks(note)
  val mandateDone = isMandateDone(note)
  /** Already matched with its second alert (the mandate's, or the spend's). */
  var paired = false
}

private val REF = Regex("(?<![0-9])[0-9]{12}(?![0-9])")
// HDFC glues it to the date: "2026-12-04:10:11:12".
private val SECOND = Regex("(?:^|[^0-9:]|-[0-9]{2}:)([0-2]?[0-9]:[0-5][0-9]:[0-5][0-9])(?![0-9:])")

/** What names one payment: its 12-digit UPI / IMPS references, and the exact second the bank gives for it. */
class PaymentMarks(val refs: Set<String>, val seconds: Set<String>)

fun paymentMarks(text: String?) = PaymentMarks(
  REF.findAll(text ?: "").map { it.value }.toSet(), SECOND.findAll(text ?: "").map { it.groupValues[1].padStart(8, '0') }.toSet(),
)

private const val TWIN_ALERT_MS = 12 * 3_600_000L
private const val TWIN_NO_ACCOUNT_MS = 2 * 3_600_000L

/**
 * Is this alert the same payment as an entry already here? Always: the same amount moving the same way on the same
 * account (one reference covers both sides of a transfer between your own accounts, and those are two entries).
 * Then a shared reference or the same exact second is proof, however many alerts a bank sends about it. Without
 * proof, being close in time (the same day for entries typed by hand: their time is a guess) counts once per entry,
 * so two real payments of the same amount stay two. An auto-pay's "success" alert comes on top of the spend alert,
 * so one of each, close together, is one payment.
 */
fun claimTwin(known: List<KnownEntry>, p: ParsedSms, accountId: String?, sms: RawSms): Boolean {
  val marks = paymentMarks(sms.body)
  fun sameMove(k: KnownEntry) = abs(k.amount - p.amount) < 0.005 && when {
    accountId == null || k.accountId == null -> k.type == p.type
    p.type == "expense" -> k.type != "income" && k.accountId == accountId
    else -> (k.type == "income" && k.accountId == accountId) || (k.type == "transfer" && k.toAccountId == accountId)
  }
  fun gap(k: KnownEntry) = abs(k.date - sms.date)
  val same = known.filter(::sameMove)
  val proven = same.filter { k -> k.marks.refs.any { it in marks.refs } || (gap(k) <= 2 * TWIN_ALERT_MS && k.marks.seconds.any { it in marks.seconds }) }
  val mandateDone = isMandateDone(sms.body)
  fun sameDay(k: KnownEntry) = toInputDate(k.date) == toInputDate(sms.date)
  if (proven.isEmpty()) same.filter { k -> !k.paired && k.mandateDone != mandateDone && (mandateDone || !k.typed) && (gap(k) <= TWIN_NO_ACCOUNT_MS || (k.typed && sameDay(k))) }.minByOrNull(::gap)?.let { it.paired = true; return true }
  val hit = proven.firstOrNull() ?: same.filter { k ->
    !k.used && (marks.refs.isEmpty() || k.marks.refs.isEmpty()) && when { // two different references: two payments
      accountId == null -> gap(k) <= TWIN_NO_ACCOUNT_MS
      k.typed -> sameDay(k)
      else -> gap(k) <= TWIN_ALERT_MS
    }
  }.minByOrNull(::gap) ?: return false
  hit.used = true
  return true
}
