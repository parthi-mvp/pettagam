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
import com.pettagam.app.statement.StatementLine
import com.pettagam.app.statement.isBillPayment
import com.pettagam.app.statement.isCashOut
import com.pettagam.app.statement.payee
import com.pettagam.app.statement.refText
import com.pettagam.app.ui.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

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
  /** Only announced ("will be deducted"), with no alert that it happened: the person should check it. */
  val announced: Boolean = false,
  /** The card this pays from `accountId`, when both are known from the start. */
  val paysCardId: String? = null,
  /** A card bill's own debit, when the bank's alert came in the same batch. */
  val paidBy: SmsCandidate? = null,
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

/**
 * Card bills already recorded, to spot the second alert for the same payment: transfers into a card, and the bill in
 * full where the transfer is less by a discount (its entry on the card keeps the card's own alert).
 */
private suspend fun recordedCardPayments(db: Db) = db.all(
  "SELECT t.amount, t.date, t.account_id, t.to_account_id, t.note, t.source FROM transactions t JOIN accounts a ON a.id = t.to_account_id WHERE t.deleted = 0 AND t.type = 'transfer' AND a.type IN ('credit_card', 'pay_later')",
).map { r -> SeenPayment(r.dbl("amount") ?: 0.0, r.long("date") ?: 0, r.str("to_account_id"), r.str("account_id"), r.str("note").takeIf { r.str("source") == "sms" || r.str("source") == "email" }) } + db.all(
  "SELECT t.note, t.date, t.account_id FROM transactions t JOIN accounts a ON a.id = t.account_id WHERE t.deleted = 0 AND t.type = 'income' AND a.type IN ('credit_card', 'pay_later') AND t.note LIKE '%payment%'",
).filter { isCardPayment(it.str("note") ?: "") }.mapNotNull { r -> amountRe.find(r.str("note")!!)?.let { SeenPayment(toNumber(it.groupValues[1]), r.long("date") ?: 0, r.str("account_id"), null, null) } }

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
  val paymentTwin = if (paysCard) isPaymentTwin(payments, account!!.id, parsed.amount, sms.date) else bankSide && billPaidBy(payments, account!!.id, parsed.amount, sms.date, sms.body) != null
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
 * Entries the other channel may have brought in already. SMS looks at emails' and statements' entries (a typed
 * one next to an SMS stays the person's call, as before); email looks at everything. Each looks at its own channel's
 * entries only for proof, since banks can send two alerts about one payment.
 */
private suspend fun knownEntries(db: Db, inbox: List<RawSms>, mail: Boolean): MutableList<KnownEntry> {
  if (inbox.isEmpty()) return mutableListOf()
  return db.all(
    "SELECT type, account_id, to_account_id, amount, date, source, note FROM transactions WHERE deleted = 0 AND date BETWEEN ? AND ? ${if (mail) "" else "AND source IN ('email', 'statement', 'sms')"}",
    listOf(inbox.minOf { it.date } - 86_400_000L, inbox.maxOf { it.date } + POSTING_MS + 86_400_000L),
  ).map {
    val source = it.str("source")
    KnownEntry(it.str("type")!!, it.str("account_id")!!, it.str("to_account_id"), it.dbl("amount") ?: 0.0, it.long("date") ?: 0, source != "sms" && source != "email", it.str("note"), used = source == (if (mail) "email" else "sms") && autopayNotice(it.str("note")) == null, posted = source == "statement")
  }.toMutableList()
}

/**
 * Also used by "paste SMS" and bank emails (`inbox` is all SMS or all email). `ai = false` (the Home check, emails)
 * never calls the AI. Alerts whose payment is already here are left out, and so are ones the person deleted, unless
 * `withDeleted` (the import screen) asks for them, marked.
 */
suspend fun buildCandidates(db: Db, inbox: List<RawSms>, ai: Boolean = true, withDeleted: Boolean = false, now: Long = System.currentTimeMillis()): List<SmsCandidate> = withContext(Dispatchers.Default) {
  val accounts = listAccounts(db)
  val categories = listCategories(db)
  val (gone, existing) = db.all("SELECT sms_hash, deleted FROM transactions WHERE sms_hash IS NOT NULL").partition { it.int("deleted") == 1 }
    .let { (a, b) -> a.map { it.str("sms_hash")!! }.toSet() to b.map { it.str("sms_hash")!! } }
  val history = pastCategories(db)
  val payments = recordedCardPayments(db).toMutableList()
  val seen = existing.toMutableSet()
  val catIds = categories.map { it.id }.toSet()
  val out = mutableListOf<SmsCandidate>()
  val known = knownEntries(db, inbox.map(::dated), mail = inbox.any { it.isMail })
  val misses = mutableListOf<RawSms>()
  // The Home check passes ai = false: it runs on every open, and must cost nothing and send nothing.
  val useAi = ai && aiSmsReady()
  val notices = mutableListOf<RawSms>()
  // Auto-pay's "success" alerts last: the spend alert, with the shop and the exact time, is the one to keep.
  for (raw in inbox.sortedBy { isMandateDone(it.body) }) {
    val p = parseSms(raw)
    val sms = dated(raw) // the hash stays the message's own
    if (p == null) {
      if (!raw.isMail && autopayNotice(raw.body) != null) { notices += raw; continue }
      val h = smsHash(raw)
      if (useAi && h !in seen && h !in gone && looksLikeTxn(sms.body)) {
        seen += h
        misses += raw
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
    if (paysCard && isPaymentTwin(payments, account!!.id, p.amount, sms.date)) continue
    val bill = if (bankSide && !deleted) billPaidBy(payments, account!!.id, p.amount, sms.date, sms.body) else null
    // The bank that was guessed for a bill may be wrong, and a debit that doesn't name a card may be something else: shown, to confirm.
    val confirms = bill != null && bill.guessed && !(bill.bankId == account?.id && namesCardBill(sms.body))
    if (bill != null && !confirms) continue
    if (bill == null && claimTwin(known, p, account?.id, sms)) continue
    known += KnownEntry(p.type, account?.id, null, p.amount, sms.date, typed = false, sms.body, used = true)
    if (paysCard && !deleted) payments += SeenPayment(p.amount, sms.date, account!!.id, null, null).also { it.used = true } // its debit is found below
    out += p.candidate(sms, account?.id, pickCategory(p, history, catIds).categoryId, account != null && !deleted).copy(deleted = deleted, paysCardId = bill?.cardId)
  }
  // Second pass: each card bill takes the bank's debit that paid it, when that is in this batch too.
  val banks = accounts.filter { !isCardLike(it.type) }.map { it.id }.toSet()
  for (c in out.filter { it.cardPayment && !it.deleted }) {
    val card = accounts.find { it.id == c.accountId }?.takeIf { isCardLike(it.type) } ?: continue
    val debits = out.filter { it.type == "expense" && !it.atm && !it.deleted && it.paysCardId == null && it.accountId in banks && abs(it.amount - c.amount) < 0.005 && abs(it.sms.date - c.sms.date) <= PAYMENT_TWIN_MS }
    val debit = likeliestDebit(debits, card, c.sms.date, { it.sms.body }, { it.sms.date }) ?: continue
    out.removeAll { it === debit }
    out[out.indexOfFirst { it === c }] = c.copy(paidBy = debit)
  }
  for (sms in notices) {
    val h = smsHash(sms)
    if (h in seen || (h in gone && !withDeleted)) continue
    seen += h
    val c = announcedBill(db, sms, h, accounts, out, now) ?: continue
    out += c.copy(categoryId = learnedCategory(history, c.merchant, "expense").takeIf { c.paysCardId == null }, selected = h !in gone, deleted = h in gone)
  }
  out.sortByDescending { it.sms.date }
  // AI is best-effort: on failure keep the rule-based results and say why.
  if (useAi) {
    try {
      aiFill(out, misses, accounts, categories, history, known)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      toast.error("AI skipped: ${e.message ?: e}")
    }
  }
  out
}

/**
 * The card bill a bank announced, once its day is over and nothing else here paid it. On the day it was due; a transfer
 * when the card is here too, else spending. Null: too early, already paid, or from an account that isn't here.
 */
private suspend fun announcedBill(db: Db, sms: RawSms, hash: String, accounts: List<Account>, found: List<SmsCandidate>, now: Long): SmsCandidate? {
  val n = autopayNotice(sms.body) ?: return null
  val from = accounts.find { !isCardLike(it.type) && it.last4?.takeLast(4) == n.account } ?: return null
  if (!n.isOver(now) || (from.openingDate != null && n.due < from.openingDate)) return null
  val card = accounts.find { isCardLike(it.type) && it.last4?.takeLast(4) == n.card }
  // "Ignore if paid": it may have been paid by hand after the notice, and the debit can post a little late.
  val window = minOf(sms.date, n.due) - 86_400_000L..n.due + PAYMENT_TWIN_MS
  val paid = found.any { !it.deleted && it.sms.date in window && (it.accountId == from.id && it.type == "expense" && paysBill(it.merchant, it.amount, n.amount) || it.accountId == card?.id && it.cardPayment && paysBill(null, it.amount, n.amount)) } ||
    db.all("SELECT * FROM transactions WHERE deleted = 0 AND type IN ('expense', 'transfer') AND date BETWEEN ? AND ? AND (account_id = ? OR to_account_id = ?)", listOf(window.first, window.last, from.id, card?.id ?: from.id))
      .map(::transactionOf).any { (it.accountId == from.id || it.type == "transfer" && it.toAccountId == card?.id) && paysBill(it.merchant, it.amount, n.amount) }
  if (paid) return null
  val p = ParsedSms("expense", n.amount, n.account, "account", "Credit Card Autopay", null, null, atm = false, cardPayment = false, via = "autopay", hash = hash)
  return p.candidate(sms.copy(date = n.due), from.id, null, true).copy(announced = true, paysCardId = card?.id)
}

/** Ask the AI about messages the rules couldn't read, and for categories the rules couldn't guess. */
private suspend fun aiFill(out: MutableList<SmsCandidate>, misses: List<RawSms>, accounts: List<Account>, categories: List<Category>, history: List<PastCategory>, known: List<KnownEntry>) {
  val uncategorised = out.filter { it.categoryId == null && !it.deleted }
  val batch = misses + uncategorised.map { it.sms }
  if (batch.isEmpty()) return
  val items = aiReadSms(batch.map { it.body }, categories.map { Cat(it.name, it.kind) })
  fun catId(name: String?, type: String) = categories.find { it.name == name && it.kind == type }?.id
  for (it in items) {
    if (it.i < misses.size) {
      val sms = misses[it.i]
      val (last4, instrument) = findLast4(sms.body, spend = it.type == "expense")
      val atm = it.type == "expense" && isAtmWithdrawal(sms.body)
      val p = ParsedSms(
        type = it.type, amount = it.amount, last4 = last4, instrument = instrument, merchant = it.merchant, balance = null,
        categoryHint = it.category, atm = atm, cardPayment = it.type == "income" && isCardPayment(sms.body),
        via = paymentMethod(sms.body, instrument, atm), hash = smsHash(sms),
      )
      val account = matchAccount(accounts, p) ?: senderAccount(accounts, sms, p)
      if (claimTwin(known, p, account?.id, dated(sms))) continue
      val learned = if (p.atm) null else learnedCategory(history, it.merchant, it.type)
      out += p.candidate(dated(sms), account?.id, learned ?: catId(it.category, it.type), account != null, ai = true)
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

/** A statement's lines as candidates, one for each and in the same order, with the category you last gave that payee. */
suspend fun statementCandidates(db: Db, account: Account, lines: List<StatementLine>): List<SmsCandidate> {
  val history = pastCategories(db)
  val categories = listCategories(db)
  val catIds = categories.map { it.id }.toSet()
  val card = isCardLike(account.type)
  val seen = mutableMapOf<String, Int>()
  return lines.map { l ->
    val type = if (l.credit) "income" else "expense"
    // The same payment twice on one day is two lines: the count keeps their ids apart.
    val key = "${account.id}|${l.date}|${l.amount}|${l.credit}|${l.text}"
    val hash = hashString("$key|${seen.merge(key, 1, Int::plus)}")
    val atm = !card && !l.credit && if (l.kind != null) l.kind == "cash" else isCashOut(l.text)
    val p = ParsedSms(
      type, l.amount, last4 = null, instrument = "account", merchant = if (atm) null else l.payee ?: payee(l.text), balance = null,
      categoryHint = guessCategory(l.text)?.takeIf { it.kind == type }?.name, atm = atm, cardPayment = card && l.credit && if (l.kind != null) l.kind == "bill" else isBillPayment(l.text),
      via = if (card) "card" else paymentMethod(l.text, "account", atm), hash = hash,
    )
    val pick = pickCategory(p, history, catIds)
    p.candidate(RawSms(STATEMENT_ID + hash, "statement", refText(l.text), l.date), account.id, pick.learnedId ?: categories.find { it.name == l.category && it.kind == type }?.id ?: pick.ruleId, true)
  }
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
  // Card payments last, so each finds the bank's own debit when that comes in the same batch.
  for (c in items.sortedBy { it.cardPayment }) {
    if (!c.selected || c.accountId == null) continue
    if (c.cardPayment && importCardPayment(db, c, accounts)) {
      n++
      continue
    }
    if (c.type == "expense" && (confirmBill(db, c) || importCredDebit(db, c, accounts))) {
      n++
      continue
    }
    val atm = c.atm && cashId != null && c.accountId != cashId
    save(
      db,
      Transaction(
        id = smsTransactionId(c.hash),
        accountId = c.accountId,
        toAccountId = if (atm) cashId else c.paysCardId,
        type = if (atm || c.paysCardId != null) "transfer" else c.type,
        amount = c.amount,
        categoryId = if (atm || c.paysCardId != null) null else c.categoryId,
        date = c.sms.date,
        merchant = c.merchant,
        note = c.sms.body.take(200),
        source = c.sms.source,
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
  val debit = if (c.paidBy != null) null else near(db, "type = 'expense'", c.sms.date).filter { it.accountId in bankIds && abs(it.amount - c.amount) < 0.005 }
    .let { l -> likeliestDebit(l, card, c.sms.date, { listOfNotNull(it.merchant, it.note).joinToString(" ") }, { it.date }) }
  if (debit != null) {
    save(db, debit.copy(type = "transfer", toAccountId = card.id, categoryId = null), silent = true)
    return true
  }
  val cred = if (c.paidBy != null) null else near(db, "type = 'expense'", c.sms.date).filter { it.accountId in bankIds && isCredDiscount(it.merchant, it.amount, c.amount) }.maxByOrNull { it.amount }
  if (cred != null) {
    save(db, cred.copy(type = "transfer", toAccountId = card.id, categoryId = null), silent = true)
    saveDiscount(db, c, card.id, c.amount - cred.amount, c.sms.body)
    return true
  }
  val from = accounts.find { it.id == c.paidBy?.accountId } ?: paymentSource(accounts, card) ?: return false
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
      note = (c.paidBy ?: c).sms.body.take(200), // the bank's own, once known: it says the bank isn't a guess
      source = c.sms.source,
      smsHash = c.hash,
      tags = tagsColumn(c.tags ?: emptyList()),
      via = c.paidBy?.via,
    ),
    silent = true,
  )
  return true
}

private suspend fun near(db: Db, where: String, date: Long) =
  db.all("SELECT * FROM transactions WHERE deleted = 0 AND $where AND date BETWEEN ? AND ?", listOf(date - PAYMENT_TWIN_MS, date + PAYMENT_TWIN_MS)).map(::transactionOf)

/** What CRED paid on top of the bank's money: it lowers what the card owes. `note`: the card's alert, which names the whole bill. */
private suspend fun saveDiscount(db: Db, c: SmsCandidate, cardId: String, amount: Double, note: String) {
  val category = seedCategoryId("Refund / Cashback")
  save(
    db,
    Transaction(
      id = smsTransactionId(c.hash), accountId = cardId, type = "income", amount = Math.round(amount * 100) / 100.0, categoryId = category.takeIf { id -> listCategories(db).any { it.id == id } },
      date = c.sms.date, merchant = "CRED discount", note = note.take(200), source = c.sms.source, smsHash = c.hash, tags = tagsColumn(emptyList()),
    ),
    silent = true,
  )
}

/** The bank's debit for a bill only the card had told us about: that transfer now has its real bank and day. */
private suspend fun confirmBill(db: Db, c: SmsCandidate): Boolean {
  val cardId = c.paysCardId ?: return false
  val bill = near(db, "type = 'transfer'", c.sms.date).filter { it.toAccountId == cardId && abs(it.amount - c.amount) < 0.005 && isCardPayment(it.note ?: "") }.minByOrNull { abs(it.date - c.sms.date) } ?: return false
  save(db, bill.copy(accountId = c.accountId!!, date = c.sms.date, note = c.sms.body.take(200), via = c.via), silent = true)
  return true
}

/** The bank's debit to CRED when the card's "payment received" is already here, as a transfer of the whole bill: it becomes what really left the bank. */
private suspend fun importCredDebit(db: Db, c: SmsCandidate, accounts: List<Account>): Boolean {
  if (accounts.find { it.id == c.accountId }?.let { isCardLike(it.type) } != false) return false
  val bill = near(db, "type = 'transfer'", c.sms.date).filter { isCardPayment(it.note ?: "") && isCredDiscount(c.merchant, c.amount, it.amount) }.minByOrNull { it.amount } ?: return false
  save(db, bill.copy(accountId = c.accountId!!, amount = c.amount, date = c.sms.date, note = c.sms.body.take(200), via = c.via), silent = true)
  saveDiscount(db, c, bill.toAccountId!!, bill.amount - c.amount, bill.note!!)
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
