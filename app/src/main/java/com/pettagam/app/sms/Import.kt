package com.pettagam.app.sms

import com.pettagam.app.db.int
import com.pettagam.app.ai.aiReadSms
import com.pettagam.app.ai.aiSmsReady
import com.pettagam.app.ai.aiSuggestCategoryAndTags
import com.pettagam.app.ai.Cat
import com.pettagam.app.catalog.bankFromSender
import com.pettagam.app.catalog.matchBank
import com.pettagam.app.catalog.networkFromText
import com.pettagam.app.db.Account
import com.pettagam.app.db.Category
import com.pettagam.app.db.Db
import com.pettagam.app.db.Transaction
import com.pettagam.app.db.dbl
import com.pettagam.app.db.emitChange
import com.pettagam.app.db.ensureCashAccount
import com.pettagam.app.db.getSetting
import com.pettagam.app.db.isCardLike
import com.pettagam.app.db.listAccounts
import com.pettagam.app.db.listCategories
import com.pettagam.app.db.long
import com.pettagam.app.db.save
import com.pettagam.app.db.seedCategoryId
import com.pettagam.app.db.setSetting
import com.pettagam.app.db.smsTransactionId
import com.pettagam.app.db.str
import com.pettagam.app.db.transactionOf
import com.pettagam.app.lib.tagsColumn
import com.pettagam.app.ui.toast
import kotlinx.coroutines.CancellationException

/** A parsed SMS on its way in: the parsed fields, plus the message and what the review picked. */
data class SmsCandidate(
  val type: String,
  val amount: Double,
  override val last4: String?,
  override val instrument: String,
  val merchant: String?,
  val balance: Double?,
  val categoryHint: String?,
  override val atm: Boolean,
  val cardPayment: Boolean,
  val via: String?,
  val hash: String,
  val sms: RawSms,
  /** matched by last 4 digits */
  val accountId: String?,
  val categoryId: String?,
  val selected: Boolean,
  /** read or categorised by the AI */
  val ai: Boolean = false,
  /** picked on the review card */
  val tags: List<String>? = null,
  /** added once and then deleted by the person: offered back, never picked by itself */
  val deleted: Boolean = false,
) : SmsDigits

private fun ParsedSms.candidate(sms: RawSms, accountId: String?, categoryId: String?, selected: Boolean, ai: Boolean = false) =
  SmsCandidate(type, amount, last4, instrument, merchant, balance, categoryHint, atm, cardPayment, via, hash, sms, accountId, categoryId, selected, ai)

/** The category each merchant last got, newest first, so imports repeat your own choices. */
private suspend fun pastCategories(db: Db) = db.all(
  """SELECT t.merchant, t.category_id, c.kind FROM transactions t
     JOIN categories c ON c.id = t.category_id AND c.deleted = 0
     WHERE t.deleted = 0 AND t.merchant IS NOT NULL AND t.type IN ('expense', 'income')
     ORDER BY t.date DESC LIMIT 5000""",
).map { PastCategory(it.str("merchant")!!, it.str("category_id")!!, it.str("kind")!!) }

/**
 * An SMS with no account digits ("You have done a UPI txn. Rs 120 debited to VPA …"): the sender's bank
 * (AD-HDFCBK → HDFC) picks your account there, but only if you have exactly one. Never for card alerts,
 * and never when the SMS quoted digits that didn't match (those belong to an account you haven't added).
 */
private fun senderAccount(accounts: List<Account>, sms: RawSms, p: SmsDigits): Account? {
  if (!p.last4.isNullOrEmpty() || p.instrument == "card") return null
  val bank = bankFromSender(sms.address) ?: return null
  val mine = accounts.filter { (it.type == "bank" || it.type == "overdraft") && matchBank(it.institution)?.id == bank.id }
  return if (mine.size == 1) mine[0] else null
}

private data class PickCategory(val learnedId: String?, val ruleId: String?, val categoryId: String?)

/** Your last choice for this merchant beats the keyword rules; the AI only sees what both miss. */
private fun pickCategory(p: ParsedSms, history: List<PastCategory>, catIds: Set<String>): PickCategory {
  val rule = p.categoryHint?.let { seedCategoryId(it) }
  val ruleId = if (rule != null && rule in catIds) rule else null
  val learnedId = if (p.atm) null else learnedCategory(history, p.merchant, p.type)
  return PickCategory(learnedId, ruleId, learnedId ?: ruleId)
}

/** Card bills already recorded (transfers into a card), to spot the second alert for the same payment. */
private suspend fun recordedCardPayments(db: Db) = db.all(
  "SELECT t.amount, t.date FROM transactions t JOIN accounts a ON a.id = t.to_account_id WHERE t.deleted = 0 AND t.type = 'transfer' AND a.type IN ('credit_card', 'pay_later')",
).map { SeenPayment(it.dbl("amount") ?: 0.0, it.long("date") ?: 0) }

data class SmsExplain(
  val parsed: ParsedSms?,
  /** The rules couldn't read it: would it still go to the AI (has an amount, isn't an OTP / promo)? */
  val looksLikeTxn: Boolean,
  val learnedId: String?,
  val ruleId: String?,
  val categoryId: String?,
  val accountId: String?,
  /** How the account was found: "digits" in the SMS, or the "sender"'s bank (no digits in the SMS). */
  val accountBy: String?,
  val senderBank: String?,
  /** A card network the text names ("VISA Card"), which would fill in the account's network. */
  val network: String?,
  /** What gets saved: expense / income, a transfer (ATM → Cash, card bill bank → card), or skipped. */
  val saveAs: String?,
  val alreadyImported: Boolean,
  val paymentTwin: Boolean,
)

/**
 * Developer tools: everything the import decides about one SMS, step by step: reading, account,
 * category, payment method, duplicates. No AI, nothing saved; already-imported messages can be tested.
 */
suspend fun explainSms(db: Db, sms: RawSms): SmsExplain {
  val accounts = listAccounts(db)
  val categories = listCategories(db)
  val history = pastCategories(db)
  val payments = recordedCardPayments(db)
  val imported = db.first("SELECT 1 FROM transactions WHERE sms_hash = ?", listOf(smsHash(sms))) != null
  val parsed = parseSms(sms)
  val senderBank = bankFromSender(sms.address)?.name
  val network = networkFromText(sms.body)
  if (parsed == null) {
    return SmsExplain(null, looksLikeTxn(sms.body), null, null, null, null, null, senderBank, network, null, imported, false)
  }
  val byDigits = matchAccount(accounts, parsed)
  val account = byDigits ?: senderAccount(accounts, sms, parsed)
  val paysCard = parsed.cardPayment && account != null && isCardLike(account.type)
  val bankSide = parsed.type == "expense" && !parsed.atm && account != null && !isCardLike(account.type)
  val paymentTwin = (paysCard || bankSide) && isPaymentTwin(payments, parsed.amount, sms.date)
  val saveAs = when {
    imported -> "skipped (already imported)"
    paymentTwin -> "skipped (duplicate payment)"
    paysCard -> "transfer bank → card"
    parsed.atm -> "transfer to Cash"
    else -> parsed.type
  }
  val pick = pickCategory(parsed, history, categories.map { it.id }.toSet())
  return SmsExplain(
    parsed, true, pick.learnedId, pick.ruleId, pick.categoryId, account?.id,
    if (byDigits != null) "digits" else if (account != null) "sender" else null,
    senderBank, network, saveAs, imported, paymentTwin,
  )
}

/**
 * Entries the other channel may have brought in already. SMS only looks at emails' entries (its own are known by
 * their hash, and a typed one next to an SMS stays the person's call, as before); email looks at everything, and at
 * emails' own entries only for proof, since banks can send two emails about one payment.
 */
private suspend fun knownEntries(db: Db, inbox: List<RawSms>, mail: Boolean): MutableList<KnownEntry> {
  if (inbox.isEmpty()) return mutableListOf()
  return db.all(
    "SELECT type, account_id, to_account_id, amount, date, source, note FROM transactions WHERE deleted = 0 AND date BETWEEN ? AND ? ${if (mail) "" else "AND source = 'email'"}",
    listOf(inbox.minOf { it.date } - 86_400_000L, inbox.maxOf { it.date } + 86_400_000L),
  ).map {
    val source = it.str("source")
    KnownEntry(it.str("type")!!, it.str("account_id")!!, it.str("to_account_id"), it.dbl("amount") ?: 0.0, it.long("date") ?: 0, source != "sms" && source != "email", it.str("note"), used = mail && source == "email")
  }.toMutableList()
}

/**
 * Also used by "paste SMS" and bank emails (`inbox` is all SMS or all email). `ai = false` (the Home check, emails)
 * never calls the AI. Alerts whose payment is already here are left out, and so are ones the person deleted, unless
 * `withDeleted` (the import screen) asks for them, marked.
 */
suspend fun buildCandidates(db: Db, inbox: List<RawSms>, ai: Boolean = true, withDeleted: Boolean = false): List<SmsCandidate> {
  val accounts = listAccounts(db)
  val categories = listCategories(db)
  val (gone, existing) = db.all("SELECT sms_hash, deleted FROM transactions WHERE sms_hash IS NOT NULL").partition { it.int("deleted") == 1 }
    .let { (a, b) -> a.map { it.str("sms_hash")!! }.toSet() to b.map { it.str("sms_hash")!! } }
  val history = pastCategories(db)
  val payments = recordedCardPayments(db).toMutableList()
  val seen = existing.toMutableSet()
  val catIds = categories.map { it.id }.toSet()
  var out = mutableListOf<SmsCandidate>()
  val known = knownEntries(db, inbox, mail = inbox.any { it.isMail })
  val misses = mutableListOf<RawSms>()
  // The Home check passes ai = false: it runs on every open, and must cost nothing and send nothing.
  val useAi = ai && aiSmsReady()
  for (sms in inbox) {
    val p = parseSms(sms)
    if (p == null) {
      val h = smsHash(sms)
      if (useAi && h !in seen && h !in gone && looksLikeTxn(sms.body)) {
        seen += h
        misses += sms
      }
      continue
    }
    val deleted = p.hash in gone
    if (p.hash in seen || (deleted && !withDeleted)) continue
    seen += p.hash
    val account = matchAccount(accounts, p) ?: senderAccount(accounts, sms, p)
    // One card payment, two alerts (the card's "payment received" and its "credited"), or the bank's own debit
    // for a payment already on the card: same money, so skip it.
    val paysCard = p.cardPayment && account != null && isCardLike(account.type)
    val bankSide = p.type == "expense" && !p.atm && account != null && !isCardLike(account.type)
    if ((paysCard || bankSide) && isPaymentTwin(payments, p.amount, sms.date)) continue
    if (claimTwin(known, p, account?.id, sms)) continue
    if (sms.isMail) known += KnownEntry(p.type, account?.id, null, p.amount, sms.date, typed = false, sms.body, used = true)
    if (paysCard && !deleted) payments += SeenPayment(p.amount, sms.date)
    out += p.candidate(sms, account?.id, pickCategory(p, history, catIds).categoryId, account != null && !deleted).copy(deleted = deleted)
  }
  // Second pass: a bank debit read before its card's "payment received" alert in this same batch.
  val cardPays = out.filter { it.cardPayment && !it.deleted }.map { SeenPayment(it.amount, it.sms.date) }
  fun isBankTwin(c: SmsCandidate): Boolean {
    val acc = accounts.find { it.id == c.accountId }
    return c.type == "expense" && !c.atm && acc != null && !isCardLike(acc.type) && isPaymentTwin(cardPays, c.amount, c.sms.date)
  }
  if (cardPays.isNotEmpty()) out = out.filter { !isBankTwin(it) }.toMutableList()
  // AI is best-effort: on failure keep the rule-based results and say why.
  if (useAi) {
    try {
      aiFill(out, misses, accounts, categories, history)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      toast.error("AI skipped: ${e.message ?: e}")
    }
  }
  return out
}

/** Ask the AI about messages the rules couldn't read, and for categories the rules couldn't guess. */
private suspend fun aiFill(out: MutableList<SmsCandidate>, misses: List<RawSms>, accounts: List<Account>, categories: List<Category>, history: List<PastCategory>) {
  val uncategorised = out.filter { it.categoryId == null && !it.deleted }
  val batch = misses + uncategorised.map { it.sms }
  if (batch.isEmpty()) return
  val items = aiReadSms(batch.map { it.body }, categories.map { Cat(it.name, it.kind) })
  fun catId(name: String?, type: String) = categories.find { it.name == name && it.kind == type }?.id
  for (it in items) {
    if (it.i < misses.size) {
      val sms = misses[it.i]
      val (last4, instrument) = findLast4(sms.body)
      val atm = it.type == "expense" && isAtmWithdrawal(sms.body)
      val p = ParsedSms(
        type = it.type, amount = it.amount, last4 = last4, instrument = instrument, merchant = it.merchant, balance = null,
        categoryHint = it.category, atm = atm, cardPayment = it.type == "income" && isCardPayment(sms.body),
        via = paymentMethod(sms.body, instrument, atm), hash = smsHash(sms),
      )
      val account = matchAccount(accounts, p) ?: senderAccount(accounts, sms, p)
      val learned = if (p.atm) null else learnedCategory(history, it.merchant, it.type)
      out += p.candidate(sms, account?.id, learned ?: catId(it.category, it.type), account != null, ai = true)
    } else {
      val c = uncategorised[it.i - misses.size]
      val id = if (it.type == c.type) catId(it.category, c.type) else null
      if (id != null) {
        val at = out.indexOfFirst { x -> x === c }
        if (at >= 0) out[at] = c.copy(categoryId = id, ai = true)
      }
    }
  }
  if (misses.isNotEmpty()) out.sortByDescending { it.sms.date }
}

data class AiTagSms(val tags: List<String>, val categoryId: String?)

/**
 * Ask the AI about one SMS the user is reviewing (they tapped "Ask AI", so this one message is sent,
 * redacted). Returns its tags from `tagNames`, and a category id only when the SMS has none yet.
 */
suspend fun aiTagSms(c: SmsCandidate, categories: List<Category>, tagNames: List<String>): AiTagSms {
  val mine = categories.filter { it.kind == c.type }
  val r = aiSuggestCategoryAndTags(listOfNotNull(c.merchant?.ifEmpty { null }, c.sms.body.ifEmpty { null }).joinToString(" "), c.type, mine.map { it.name }, tagNames)
  val categoryId = if (c.categoryId != null) null else mine.find { it.name == r.category }?.id
  return AiTagSms(r.tags, categoryId)
}

/**
 * Learn from imported alerts:
 * - digits: when an alert quoted digits no account has and the user chose the account, remember them
 *   (a debit card's on a bank account, else the account's own), so the next alert matches by itself;
 * - network: a card alert that names it ("VISA Card XX8013", "RuPay Credit Card") fills in an
 *   account's network when it isn't set yet. A choice already made is never overwritten.
 */
private suspend fun learnDigits(db: Db, imported: List<SmsCandidate>) {
  val accounts = listAccounts(db)
  val learned = mutableSetOf<String>()
  for (c in imported) {
    if (c.accountId == null || c.accountId in learned) continue
    val a = accounts.find { it.id == c.accountId } ?: continue
    val bank = a.type == "bank" || a.type == "overdraft"
    var row = a
    var digits = false
    if (!c.last4.isNullOrEmpty() && matchAccount(accounts, c) == null) {
      if (c.instrument == "card" && bank && a.cardLast4.isNullOrEmpty()) { row = row.copy(cardLast4 = c.last4); digits = true }
      else if (a.last4.isNullOrEmpty()) { row = row.copy(last4 = c.last4); digits = true }
    }
    val network = if (a.network.isNullOrEmpty() && c.instrument == "card") networkFromText(c.sms.body) else null
    if (!digits && network == null) continue
    if (network != null) row = row.copy(network = network)
    save(db, row, silent = true)
    learned += a.id
  }
  if (learned.isNotEmpty()) emitChange("accounts")
}

suspend fun importCandidates(db: Db, items: List<SmsCandidate>): Int {
  var n = 0
  // ATM withdrawals move money into Cash; created only if one is being imported.
  val cashId = if (items.any { it.selected && it.accountId != null && it.atm }) ensureCashAccount(db) else null
  val accounts = listAccounts(db)
  for (c in items) {
    if (!c.selected || c.accountId == null) continue
    if (c.cardPayment && importCardPayment(db, c, accounts)) {
      n++
      continue
    }
    val atm = c.atm && cashId != null && c.accountId != cashId
    save(
      db,
      Transaction(
        id = smsTransactionId(c.hash),
        accountId = c.accountId,
        toAccountId = if (atm) cashId else null,
        type = if (atm) "transfer" else c.type,
        amount = c.amount,
        categoryId = if (atm) null else c.categoryId,
        date = c.sms.date,
        merchant = c.merchant,
        note = c.sms.body.take(200),
        source = if (c.sms.isMail) "email" else "sms",
        smsHash = c.hash,
        tags = tagsColumn(c.tags ?: emptyList()),
        via = if (c.atm) "atm" else c.via,
      ),
      silent = true,
    )
    n++
  }
  learnDigits(db, items.filter { it.selected && it.accountId != null })
  emitChange("transactions")
  return n
}

/**
 * A card bill payment is money moving from a bank to the card, never income. If the bank's own debit is
 * already here (e.g. "Sent … To CRED Club", imported as spending), that entry becomes the transfer;
 * otherwise a transfer from the likeliest bank account is added. False when there's no bank to pay from
 * (the caller then saves it as before).
 */
private suspend fun importCardPayment(db: Db, c: SmsCandidate, accounts: List<Account>): Boolean {
  val card = accounts.find { it.id == c.accountId }
  if (card == null || !isCardLike(card.type)) return false
  val bankIds = accounts.filter { !isCardLike(it.type) }.map { it.id }
  val debit = if (bankIds.isNotEmpty()) db.first(
    """SELECT * FROM transactions WHERE deleted = 0 AND type = 'expense' AND ABS(amount - ?) < 0.005 AND ABS(date - ?) <= ?
         AND account_id IN (${bankIds.joinToString(",") { "?" }}) ORDER BY ABS(date - ?) LIMIT 1""",
    listOf<Any?>(c.amount, c.sms.date, PAYMENT_TWIN_MS) + bankIds + c.sms.date,
  )?.let(::transactionOf) else null
  if (debit != null) {
    save(db, debit.copy(type = "transfer", toAccountId = card.id, categoryId = null), silent = true)
    return true
  }
  val from = paymentSource(accounts, card) ?: return false
  save(
    db,
    Transaction(
      id = smsTransactionId(c.hash),
      accountId = from.id,
      toAccountId = card.id,
      type = "transfer",
      amount = c.amount,
      categoryId = null,
      date = c.sms.date,
      merchant = c.merchant,
      note = c.sms.body.take(200),
      source = if (c.sms.isMail) "email" else "sms",
      smsHash = c.hash,
      tags = tagsColumn(c.tags ?: emptyList()),
      via = null,
    ),
    silent = true,
  )
  return true
}

/**
 * Move "since last import" forward after a scan that started at or before it. A scan of an older,
 * separate window (e.g. "Last month" after a long gap) leaves it alone, so the gap is still covered.
 */
suspend fun advanceSmsCursor(db: Db, inbox: List<RawSms>, from: Long, key: String = "sms_cursor") {
  val cursor = getSetting(db, key)?.toLongOrNull() ?: 0
  if (cursor > 0 && from > cursor) return
  val latest = inbox.maxOfOrNull { it.date } ?: 0
  if (latest > cursor) setSetting(db, key, latest.toString())
}
