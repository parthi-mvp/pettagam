package com.pettagam.app.statement

import com.pettagam.app.db.Account
import com.pettagam.app.db.Db
import com.pettagam.app.db.Transaction
import com.pettagam.app.db.accountBalances
import com.pettagam.app.db.creditOn
import com.pettagam.app.db.isCardLike
import com.pettagam.app.db.listAccounts
import com.pettagam.app.db.save
import com.pettagam.app.db.transactionOf
import com.pettagam.app.sms.SmsCandidate
import com.pettagam.app.sms.paymentMarks
import com.pettagam.app.sms.statementCandidates
import kotlin.math.abs

/** Days a payment may take to reach the statement (a card swipe posts 1–3 days later). */
private const val POSTING_MS = 4 * 86_400_000L

/**
 * Which entry each line is: line index → entry index, each used once. Same amount the same way; a shared UPI / IMPS
 * reference settles it, two different ones rule it out, otherwise the closest in time wins.
 */
fun matchLines(lines: List<StatementLine>, entries: List<Transaction>, accountId: String): Map<Int, Int> {
  class Pair(val line: Int, val entry: Int, val proven: Boolean, val gap: Long)
  val refs = entries.map { paymentMarks(it.note).refs }
  val pairs = lines.flatMapIndexed { i, l ->
    val mine = paymentMarks(refText(l.text)).refs
    entries.indices.mapNotNull { k ->
      val e = entries[k]
      val gap = abs(e.date - l.date)
      if (abs(e.amount - l.amount) >= 0.005 || e.creditOn(accountId) != l.credit || gap > POSTING_MS) return@mapNotNull null
      val proven = refs[k].any { it in mine }
      if (!proven && mine.isNotEmpty() && refs[k].isNotEmpty()) null else Pair(i, k, proven, gap)
    }
  }.sortedWith(compareBy({ !it.proven }, { it.gap }))
  val out = mutableMapOf<Int, Int>()
  val used = mutableSetOf<Int>()
  for (p in pairs) if (p.line !in out && used.add(p.entry)) out[p.line] = p.entry
  return out
}

/** HDFC pads references to 16 digits ("0000533512345678"); alerts quote the 12. */
internal fun refText(text: String) = text.replace(Regex("(?<!\\d)0{4}(?=\\d{12}(?!\\d))"), "")

class Missing(val candidate: SmsCandidate, val credit: Boolean, /** The same payment seems to be on this other account. */ val elsewhere: String?)

class Review(val account: Account, val matched: Int, val missing: List<Missing>, val extra: List<Transaction>, /** What the app had at the statement's end; null when the account starts after that, so there's nothing to compare. */ val balance: Double?)

suspend fun review(db: Db, s: Statement, accountId: String): Review? {
  val accounts = listAccounts(db)
  val account = accounts.find { it.id == accountId } ?: return null
  val near = db.all("SELECT * FROM transactions WHERE deleted = 0 AND date >= ? AND date < ? ORDER BY date", listOf(s.start - POSTING_MS, s.end + POSTING_MS)).map(::transactionOf)
  val (mine, others) = near.partition { it.accountId == accountId || it.toAccountId == accountId }
  val found = matchLines(s.lines, mine, accountId)
  val used = found.values.toMutableSet()
  // A card bill paid for less (CRED) is two entries here, what left the bank and the discount, and one line on the card's statement.
  val split = s.lines.indices.filter { i ->
    val l = s.lines[i]
    if (i in found || !l.credit || !isCardLike(account.type)) return@filter false
    val free = mine.indices.filter { it !in used && mine[it].creditOn(accountId) && abs(mine[it].date - l.date) <= POSTING_MS }
    val pair = free.filter { mine[it].type == "transfer" }.firstNotNullOfOrNull { t -> free.find { mine[it].type == "income" && abs(mine[t].amount + mine[it].amount - l.amount) < 0.005 }?.let { listOf(t, it) } }
    pair != null && used.addAll(pair)
  }.toSet()
  val missing = statementCandidates(db, account, s.lines).withIndex().filter { it.index !in found && it.index !in split }.map { (i, c) ->
    val l = s.lines[i]
    val twin = if (c.cardPayment) null else others.find { abs(it.amount - l.amount) < 0.005 && (it.type == "income") == l.credit && abs(it.date - l.date) <= 86_400_000L }
    Missing(c, l.credit, twin?.let { t -> accounts.find { it.id == t.accountId }?.name })
  }
  return Review(
    account, found.size + split.size, missing, mine.filterIndexed { k, e -> k !in used && e.date >= s.start && e.date < s.end },
    if (account.openingDate != null && account.openingDate > s.end) null else accountBalances(db, s.end)[accountId] ?: 0.0,
  )
}

/** What adding a line does to the account's balance (a card's balance is what it owes): nothing if it's from before the account's opening date. */
fun effect(account: Account, m: Missing) = if (account.openingDate != null && m.candidate.sms.date < account.openingDate) 0.0 else if (m.credit != isCardLike(account.type)) m.candidate.amount else -m.candidate.amount

/** Cards round the total due to the rupee. */
fun settled(gap: Double, card: Boolean) = abs(gap) < if (card) 1.0 else 0.01

/** Every line is here and the balance is still off by `gap`: then the starting point was wrong. */
suspend fun correctOpening(db: Db, account: Account, gap: Double) = save(db, account.copy(openingBalance = account.openingBalance + gap))
