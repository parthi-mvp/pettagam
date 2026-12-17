package com.pettagam.app.sms

// Parses Indian bank / credit-card / UPI transaction SMS into structured entries.
// Pure Kotlin (no Android) so it runs in JVM unit tests (app/src/test).

/** The part of a parsed SMS that picks the account (match.ts takes a Pick of these). */
interface SmsDigits {
  val last4: String?
  /** "card" | "account" | "upi" | "unknown" */
  val instrument: String
  val atm: Boolean
}

data class ParsedSms(
  /** "expense" | "income" */
  val type: String,
  val amount: Double,
  /** account / card digits for matching an Account */
  override val last4: String?,
  override val instrument: String,
  val merchant: String?,
  /** "Avl Bal" / "Avl Lmt" if present */
  val balance: Double?,
  /** matches a default category name */
  val categoryHint: String?,
  /** Cash taken out at an ATM: imported as a transfer to Cash, not as spending. */
  override val atm: Boolean,
  /** A credit card bill payment reaching the card: imported as a transfer from a bank, not as income. */
  val cardPayment: Boolean,
  /** How the money moved (UPI, card, NEFT…), shown on the entry. Null when the SMS doesn't say. */
  val via: String?,
  /** dedupe key */
  val hash: String,
) : SmsDigits

data class RawSms(val id: String? = null, val address: String, val body: String, val date: Long)

// ---- JS regex semantics on Android ----
// Android's regex engine (ICU) treats \d \w \b \s as Unicode; JS (without the u flag) treats \d \w \b as
// ASCII and \s as its own whitespace set. Patterns are written as in the TS source and translated here,
// so parsing and the dedupe hash match the Expo app on every message.

private const val JS_SPACE = "\\t\\n\\u000B\\f\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF"
private const val WORD = "A-Za-z0-9_"
private const val BOUNDARY = "(?:(?<=[$WORD])(?![$WORD])|(?<![$WORD])(?=[$WORD]))"
private val JS_SPACE_CHARS = (listOf('\t', '\n', '\u000B', '\u000C', '\r', ' ', ' ', ' ', ' ', ' ', ' ', ' ', '　', '﻿') + (' '..' ')).toSet()

/** A JS regex source + flags ("i", "g" is implied by the call used) as a Kotlin Regex with JS meaning. */
internal fun jsRegex(source: String, flags: String = ""): Regex {
  val out = StringBuilder()
  var inClass = false
  var i = 0
  while (i < source.length) {
    val c = source[i]
    if (c == '\\' && i + 1 < source.length) {
      val n = source[i + 1]
      out.append(
        when {
          inClass && n == 'd' -> "0-9"
          inClass && n == 'w' -> WORD
          inClass && n == 's' -> JS_SPACE
          n == 'd' -> "[0-9]"
          n == 'D' -> "[^0-9]"
          n == 'w' -> "[$WORD]"
          n == 'W' -> "[^$WORD]"
          n == 's' -> "[$JS_SPACE]"
          n == 'S' -> "[^$JS_SPACE]"
          n == 'b' -> BOUNDARY
          else -> "\\$n"
        },
      )
      i += 2
      continue
    }
    when {
      inClass && c == '[' -> out.append("\\[") // literal in JS
      inClass && c == '&' -> out.append("\\&") // "&&" is intersection in Java
      !inClass && c == '[' -> { inClass = true; out.append(c) }
      inClass && c == ']' -> { inClass = false; out.append(c) }
      !inClass && c == '$' -> out.append("\\z") // JS $ without m: end of input only
      else -> out.append(c)
    }
    i++
  }
  return if ('i' in flags) Regex(out.toString(), RegexOption.IGNORE_CASE) else Regex(out.toString())
}

/** JS String.prototype.trim (its whitespace set, not Kotlin's). */
internal fun jsTrim(s: String) = s.trim { it in JS_SPACE_CHARS }

private val SPACES = jsRegex("""\s+""")

/** body.replace(/\s+/g, ' ') */
internal fun collapse(s: String) = s.replace(SPACES, " ")

private val ATM_RE = jsRegex("""\batm\b(?![\s\/-]*(?:pin\b|(?:cum[\s-]*)?(?:debit[\s-]*)?card\b))|\bwithdrawn\b.{0,60}\batm\b|cash withdrawal|cash wdl|\batm ?wdl\b|\bnfs\b|withdrawn at|cash w\/d""", "i")
private val DEPOSIT_RE = jsRegex("""\b(?:deposit(?:ed)?|credited)\b""", "i")

/** An ATM / cash withdrawal alert (a debit that moves money into your wallet, not spending). */
fun isAtmWithdrawal(body: String) = ATM_RE.containsMatchIn(body) && !DEPOSIT_RE.containsMatchIn(body)

// "PAYMENT OF Rs. 341517.00 RECEIVED TOWARDS YOUR CREDIT CARD", "Payment of Rs 341517 was credited to your card ending 5267".
private val CARD_PAYMENT_RE = jsRegex("""\bpayment\b.{0,80}?\b(?:received|credited)\b.{0,40}?\b(?:credit\s*)?card\b""", "i")

/** A bill payment arriving on a credit card (money moved from a bank, not earned). */
fun isCardPayment(body: String) = CARD_PAYMENT_RE.containsMatchIn(collapse(body))

/** NEFT, IMPS, RTGS and net banking are one thing to a spender (bank to bank), so they share "transfer". Via: upi | card | transfer | atm | autopay | cheque */
val VIA_LABELS: Map<String, String> = linkedMapOf(
  "upi" to "UPI",
  "card" to "Card",
  "transfer" to "Bank transfer",
  "atm" to "ATM",
  "autopay" to "Auto-debit",
  "cheque" to "Cheque",
)

/** Label for a stored payment method, or null when not recorded. */
fun viaLabel(via: String?) = if (!via.isNullOrEmpty()) VIA_LABELS[via] else null

private val VIA_UPI = jsRegex("""\bupi\b|\bvpa\b|@(?:ok\w+|ybl|ibl|axl|paytm|upi|apl|yapl)\b""", "i")
private val VIA_TRANSFER = jsRegex("""\b(?:imps|neft|rtgs)\b|net ?banking""", "i")
private val VIA_AUTOPAY = jsRegex("""\b(?:nach|ecs|e-?mandate|autopay|auto-?debit|standing instruction)\b""", "i")
private val VIA_CHEQUE = jsRegex("""\b(?:cheque|chq)\b""", "i")

/** How an SMS says the money moved. First match wins: the specific rails before the generic "card". */
fun paymentMethod(body: String, instrument: String, atm: Boolean): String? {
  val b = collapse(body)
  if (atm) return "atm"
  if (VIA_UPI.containsMatchIn(b)) return "upi"
  if (VIA_TRANSFER.containsMatchIn(b)) return "transfer"
  if (VIA_AUTOPAY.containsMatchIn(b)) return "autopay"
  if (VIA_CHEQUE.containsMatchIn(b)) return "cheque"
  if (instrument == "card") return "card"
  return null
}

private const val AMOUNT = """(?:rs\.?|inr|₹)\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)"""
internal val amountRe = jsRegex(AMOUNT, "i")
private const val BALANCE =
  """(?:avl\.?|avail(?:able)?\.?|a\/c|clear|total)?\s*(?:bal(?:ance)?|lmt|limit)\.?\s*(?:is|:|-)?\s*(?:rs\.?|inr|₹)\s*(-?[0-9][0-9,]*(?:\.[0-9]{1,2})?)"""
private val balanceRe = jsRegex(BALANCE, "i")

/** "Your payment for Acme is registered for E-mandate": auto-pay was set up; the payment itself has its own alert. */
internal const val MANDATE_SET_UP = """registered for (?:an? |the )?(?:e-?mandate|auto-?pay|standing instruction)"""

private val SKIP = listOf(
  """\botp\b""",
  """one[\s-]?time[\s-]?password""",
  """verification code""",
  """will be (?:debited|deducted|charged|credited)""",
  """\bis due\b|due date|due on|min(?:imum)?\.? (?:amt|amount) due|total (?:amt|amount) due""",
  """\brequest(?:ed)?\b.*\bcollect\b|has requested""",
  """\b(?:declined|failed|unsuccessful|reversed? (?:is )?initiated)\b""",
  """pre-?approved|\boffers?\b|eligible for|apply now|\bwin\b|cashback up to""",
  """e-?mandate.*(?:registered|created)|autopay.*(?:registered|set up)""",
  MANDATE_SET_UP,
).map { jsRegex(it, "i") }

// "Never share your OTP", on many real alerts. One that also holds a code ("don't share OTP 123456") is an OTP message.
private val OTP_WARNING = jsRegex("""\b(?:never|do ?n[o'’]t|not)\b[^.!0-9]{0,60}\b(?:otp|one[\s-]?time[\s-]?password|verification code)\b(?![^.]{0,20}\b[0-9]{4,8}\b)""", "i")

/** An OTP, promo, reminder or failure: not money that moved. */
internal fun skips(text: String): Boolean {
  val t = text.replace(OTP_WARNING, " ")
  return SKIP.any { it.containsMatchIn(t) }
}

internal val DEBIT_WORDS = jsRegex("""\b(debited|deducted|debit(?:ed)? by|spent|withdrawn|withdrawal|paid|sent|purchase|charged|debit|txn of|used at|dr\b)""", "i")
internal val CREDIT_WORDS = jsRegex("""\b(credited|received|deposited|refund(?:ed)?|reversed|credit(?:ed)? (?:to|in)|cr\b|payment of .* received)""", "i")

private val DEBIT_CARD = jsRegex("""\bdebit[\s-]*card\b""", "i")

private class Rule(val re: Regex, val name: String, val kind: String)

// First match wins, so specific rules sit above broad ones (tax refund before refund, recharge before bills).
private val CATEGORY_RULES = listOf(
  Rule(jsRegex("""salary|sal cr|payroll""", "i"), "Salary", "income"),
  Rule(jsRegex("""bonus|incentive""", "i"), "Bonus & Incentives", "income"),
  Rule(jsRegex("""pension""", "i"), "Pension", "income"),
  Rule(jsRegex("""it refund|income ?tax refund|cpc refund|tax refund""", "i"), "Tax Refund", "income"),
  Rule(jsRegex("""reimb""", "i"), "Reimbursements", "income"),
  Rule(jsRegex("""interest|int\.? ?pd|dividend|\bdiv\b""", "i"), "Interest & Dividends", "income"),
  Rule(jsRegex("""refund|cashback|reversal|reversed""", "i"), "Refund / Cashback", "income"),
  Rule(jsRegex("""advance tax|self assessment tax|income ?tax|tin-?nsdl|property tax|challan""", "i"), "Taxes", "expense"),
  Rule(jsRegex("""\blic\b|policybazaar|acko|star health|hdfc ergo|insurance|premium""", "i"), "Insurance", "expense"),
  Rule(jsRegex("""netflix|hotstar|prime video|spotify|youtube|sonyliv|zee5|apple\.com|google play|icloud|jiocinema""", "i"), "Subscriptions", "expense"),
  Rule(jsRegex("""recharge|airtel|jio|vodafone|\bvi\b|bsnl|broadband|act fibernet|hathway|excitel""", "i"), "Mobile & Internet", "expense"),
  Rule(jsRegex("""urban ?company|salon|parlour|lakme|naturals""", "i"), "Personal Care", "expense"),
  Rule(jsRegex("""firstcry|hamleys|daycare|creche""", "i"), "Family & Kids", "expense"),
  Rule(jsRegex("""supertails|heads up for tails|petsy|veterinary|\bvet\b""", "i"), "Pets", "expense"),
  Rule(jsRegex("""ferns|\bfnp\b|\bigp\b|giftcard|gift card""", "i"), "Gifts & Festivals", "expense"),
  Rule(jsRegex("""temple|devasthanam|tirumala|\bttd\b|donation|charity|trust""", "i"), "Religious & Charity", "expense"),
  Rule(jsRegex("""annual fee|late (?:payment )?fee|penal|finance charge|forex markup""", "i"), "Fees & Charges", "expense"),
  Rule(jsRegex("""swiggy|zomato|restaurant|cafe|domino|pizza|kfc|mcdonald|starbucks|eatsure""", "i"), "Food & Dining", "expense"),
  Rule(jsRegex("""bigbasket|blinkit|zepto|grofers|dmart|reliance ?fresh|more retail|instamart|jiomart|supermarket""", "i"), "Groceries", "expense"),
  Rule(jsRegex("""irctc|makemytrip|goibibo|indigo|air ?india|vistara|cleartrip|oyo|redbus|booking\.com|airbnb""", "i"), "Travel", "expense"),
  Rule(jsRegex("""petrol|fuel|hpcl|iocl|bpcl|indian ?oil|shell|uber|ola\b|rapido|metro|fastag|parking""", "i"), "Fuel & Transport", "expense"),
  Rule(jsRegex("""electricity|bescom|tneb|tangedco|msedcl|water|gas|indane|bharat ?gas|hp ?gas|dth|tata ?play|bill ?pay|bbps""", "i"), "Bills & Utilities", "expense"),
  Rule(jsRegex("""bookmyshow|pvr|inox|district|cinepolis""", "i"), "Entertainment", "expense"),
  Rule(jsRegex("""pharma|apollo|medplus|hospital|clinic|diagnostic|1mg|netmeds|pharmeasy|lab\b""", "i"), "Health", "expense"),
  Rule(jsRegex("""school|college|tuition|udemy|coursera|byju|fees""", "i"), "Education", "expense"),
  Rule(jsRegex("""\bemi\b|loan|nach|ecs""", "i"), "EMI & Loans", "expense"),
  Rule(jsRegex("""rent|nobroker|maintenance|society""", "i"), "Rent & Housing", "expense"),
  Rule(jsRegex("""amazon|flipkart|myntra|ajio|meesho|nykaa|croma|reliance digital|tata ?cliq|decathlon|ikea""", "i"), "Shopping", "expense"),
)

/** Number(s.replace(/,/g, '')): NaN when it isn't a number. */
fun toNumber(s: String): Double = s.replace(",", "").let { if (jsTrim(it).isEmpty()) 0.0 else jsTrim(it).toDoubleOrNull() ?: Double.NaN }

/** FNV-1a 32-bit hash → hex. Stable across devices for dedupe (same UTF-16 units as the JS charCodeAt loop). */
fun hashString(s: String): String {
  var h = 0x811c9dc5.toInt()
  for (ch in s) {
    h = h xor ch.code
    h *= 0x01000193
  }
  return (h.toLong() and 0xffffffffL).toString(16).padStart(8, '0')
}

data class FindLast4(val last4: String?, val instrument: String)

private val CARD_DIGITS = jsRegex(
  """(?:credit card|debit card|card|cc)\b(?:\s*(?:no\.?|number))?(?:\s*(?:ending|ending with|ends with|end))?\s*[:\-]?\s*[x*#.\s]*([0-9]{4,6})\b""", "i",
)
private val ACCT_DIGITS_FIND = jsRegex(
  """(?:a\/c|a\/c\.|acct|account|ac)\b(?:\s*(?:no\.?|number))?(?:\s*(?:ending|ending with|ends with))?\s*[:\-]?\s*[x*#.\s]*([0-9]{3,6})\b""", "i",
)
private val UPI_WORD = jsRegex("""\bupi\b|vpa""", "i")

/** `spend`: money going out, where the first one named is what paid ("debited from A/c XX1234 towards Credit Card XX9012"). */
fun findLast4(body: String, spend: Boolean = false): FindLast4 {
  val card = CARD_DIGITS.find(body)
  val acct = ACCT_DIGITS_FIND.find(body)
  if (card != null && !(spend && acct != null && acct.range.first < card.range.first)) return FindLast4(card.groupValues[1].takeLast(4), "card")
  if (acct != null) return FindLast4(acct.groupValues[1].takeLast(4), "account")
  if (UPI_WORD.containsMatchIn(body)) return FindLast4(null, "upi")
  return FindLast4(null, "unknown")
}

private const val STOP = """(?=\s+on\b|\s+via\b|\s+ref|\s+upi|\s+avl|\s+bal|\s+info|\s+using|\s+for\b|\s+dated|\s+txn|\.(?:\s|$)|,|;|\(|-\s|$)"""

private val EXPENSE_MERCHANT = listOf(
  jsRegex("""\bat\s+([A-Za-z0-9&@.'_*/ -]{2,40}?)$STOP""", "i"),
  jsRegex("""\bto\s+(?:vpa\s+)?([A-Za-z0-9&@.'_/ -]{2,40}?)$STOP""", "i"),
  jsRegex("""\b(?:towards|for)\s+([A-Za-z0-9&@.'_/ -]{2,40}?)$STOP""", "i"),
  jsRegex(""";\s*([A-Za-z0-9&@.'_ -]{2,40}?)\s+credited""", "i"),
)
private val INCOME_MERCHANT = listOf(
  jsRegex("""\b(?:from|by)\s+(?:vpa\s+)?([A-Za-z0-9&@.'_/ -]{2,40}?)$STOP""", "i"),
  jsRegex("""\binfo[:\-]?\s*([A-Za-z0-9&@.'_/ -]{2,40}?)$STOP""", "i"),
)
private val TWO_SPACES = jsRegex("""\s{2,}""")
private val NOT_MERCHANT = jsRegex("""^(?:your|a\/c|ac|acct|account|card|rs|inr|the)\b""", "i")
private val ONLY_DIGITS = jsRegex("""^[x*\d\s]+$""", "i")
private val RAIL_PREFIX = jsRegex("""^(?:neft|imps|rtgs|upi)[-/: ]*""", "i")

private fun findMerchant(body: String, type: String): String? {
  for (re in if (type == "expense") EXPENSE_MERCHANT else INCOME_MERCHANT) {
    val m = re.find(body) ?: continue
    var name = jsTrim(m.groupValues[1]).replace(TWO_SPACES, " ")
    // Drop obvious non-merchants.
    if (NOT_MERCHANT.containsMatchIn(name)) continue
    if (ONLY_DIGITS.containsMatchIn(name)) continue
    name = jsTrim(name.replaceFirst(RAIL_PREFIX, ""))
    if (name.length >= 2) return name.take(40)
  }
  return null
}

/** Has an amount and isn't an OTP / promo / reminder: worth asking the AI about when the rules can't parse it. */
fun looksLikeTxn(body: String): Boolean {
  val b = collapse(body)
  return !skips(b) && amountRe.containsMatchIn(b)
}

private val NUMBERS = jsRegex("""\d[\d,]*(?:\.\d+)?""")
private val GREETING = jsRegex("""\b(?:dear|hi|hello)\s+[a-z][a-z .]{0,40}?(?=\s*[,:!-]|\s+(?:your|rs\b|inr|₹))""", "i")
private val UPI_ID = jsRegex("""[\w.-]+@([a-z][a-z0-9]*)\b""", "i")
private val ACCT_DIGITS = jsRegex("""(\b(?:a\/c|acct|account|ac|card|cc|ending(?: with)?|ends with|end)\b[\s:.-]*(?:no\.?|number)?[\s:.-]*)[x*#.]*\s?\d{3,6}\b""", "i")
private val MASKED = jsRegex("""[x*]{2,}\s?\d+""", "i")
private val LONG_NUMBER = jsRegex("""\d{9,}""")

/**
 * Strip what the AI doesn't need before an SMS leaves the phone: account/card digits, balances,
 * the "Dear <name>" greeting, the personal part of UPI IDs, and long reference or phone numbers.
 * Amount, date and merchant stay so the AI can still read the transaction.
 */
fun redactSms(body: String): String = body
  .replace(balanceRe) { m -> m.value.replace(NUMBERS, "####") }
  .replace(GREETING, "Dear customer")
  .replace(UPI_ID, "****@$1")
  .replace(ACCT_DIGITS, "$1XX####")
  .replace(MASKED, "XX####")
  .replace(LONG_NUMBER, "#########")

/** A bank email read through the same rules carries its Gmail id with this in front. */
const val MAIL_ID = "gmail:"
val RawSms.isMail get() = id?.startsWith(MAIL_ID) == true

/** A line of a bank statement, going through the same import. */
const val STATEMENT_ID = "statement:"

/** Saved as the entry's source. */
val RawSms.source get() = if (isMail) "email" else if (id?.startsWith(STATEMENT_ID) == true) "statement" else "sms"

/** An email's own id identifies it, whatever part of its text the rules end up using. */
fun smsHash(sms: RawSms) = if (sms.isMail) hashString(sms.id!!) else hashString("${sms.address}|${sms.date}|${jsTrim(collapse(sms.body))}")

data class GuessCategory(val name: String, val kind: String)

fun guessCategory(text: String): GuessCategory? {
  for (r in CATEGORY_RULES) if (r.re.containsMatchIn(text)) return GuessCategory(r.name, r.kind)
  return null
}

/** Returns null for non-transaction messages (OTP, promos, reminders, failures). */
fun parseSms(sms: RawSms): ParsedSms? {
  val body = jsTrim(collapse(sms.body))
  if (skips(body)) return null

  // Remove the balance clause before finding the transaction amount.
  val balMatch = balanceRe.find(body)
  val balance = balMatch?.let { toNumber(it.groupValues[1]) }
  val bodyNoBal = if (balMatch != null) body.replaceFirst(balMatch.value, " ") else body

  val amt = amountRe.find(bodyNoBal) ?: return null
  val amount = toNumber(amt.groupValues[1])
  if (!amount.isFinite() || amount <= 0) return null

  // "Debit Card" names a card, it doesn't say money left: only when nothing else says what happened.
  val words = bodyNoBal.replace(DEBIT_CARD, "card")
  val d = DEBIT_WORDS.find(words)
  val c = CREDIT_WORDS.find(words)
  val type = when {
    d != null && c != null -> if (d.range.first <= c.range.first) "expense" else "income"
    d != null -> "expense"
    c != null -> "income"
    words != bodyNoBal || isMandateDone(body) -> "expense" // "Thanks for using your Debit Card", or "AutoPay (E-mandate) Success! For … Txn Amt:INR…"
    else -> return null
  }

  val (last4, instrument) = findLast4(body, spend = type == "expense")
  val atm = type == "expense" && isAtmWithdrawal(body)
  val cardPayment = type == "income" && isCardPayment(body)
  val merchant = if (atm) "ATM withdrawal" else if (cardPayment) "Card bill payment" else findMerchant(bodyNoBal, type)
  val guess = if (atm || cardPayment) null else guessCategory("${merchant ?: ""} $body")
  // Don't tag an expense with an income category or vice-versa.
  val categoryHint = if (guess != null && guess.kind == type) guess.name else null

  return ParsedSms(
    type, amount, last4, instrument, merchant, balance, categoryHint, atm, cardPayment,
    via = if (cardPayment) null else paymentMethod(body, instrument, atm),
    hash = smsHash(sms),
  )
}
