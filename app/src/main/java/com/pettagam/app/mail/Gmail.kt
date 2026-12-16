package com.pettagam.app.mail

import java.util.Optional
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.Dispatchers
import java.util.concurrent.ConcurrentHashMap
import android.os.SystemClock
import com.pettagam.app.BuildConfig
import android.util.Log
import com.pettagam.app.App
import com.pettagam.app.catalog.Bank
import com.pettagam.app.catalog.BANKS
import com.pettagam.app.catalog.bankFromMail
import com.pettagam.app.catalog.mailDomains
import com.pettagam.app.catalog.matchBank
import com.pettagam.app.db.Db
import com.pettagam.app.db.getSetting
import com.pettagam.app.db.listAccounts
import com.pettagam.app.db.setSetting
import com.pettagam.app.db.str
import com.pettagam.app.sms.MAIL_ID
import com.pettagam.app.sms.RawSms
import com.pettagam.app.sms.parseSms
import com.pettagam.app.sms.smsHash
import com.pettagam.app.sync.GoogleError
import com.pettagam.app.sync.GoogleSession
import com.pettagam.app.sync.describeSyncError
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicInteger

// Reads bank emails straight from Gmail to this phone: read-only, only from the banks of your own accounts, never to a
// server or the AI. The app can't send, change or delete mail with this permission.
private const val SCOPE = "https://www.googleapis.com/auth/gmail.readonly"
private const val API = "https://gmail.googleapis.com/gmail/v1/users/me"
const val MAIL_ACCOUNT = "gmail_account"
const val MAIL_CURSOR = "gmail_cursor"

/** shortcut: newest 500 bank emails per scan; a longer range is cut short (the screen says so). */
const val MAIL_LIMIT = 500

private val gmail = GoogleSession("Gmail", SCOPE, MAIL_ACCOUNT)

/** Account picker and consent. The address, or null if cancelled. */
suspend fun connectGmail(db: Db): String? {
  if (!gmail.signIn()) return null
  val email = JSONObject(gmail.fetch("$API/profile".toHttpUrl())).getString("emailAddress")
  setSetting(db, MAIL_ACCOUNT, email)
  return email
}

suspend fun disconnectGmail(db: Db) {
  gmail.signOut()
  readBefore.clear()
  setSetting(db, MAIL_ACCOUNT, "")
}

suspend fun gmailAccount(db: Db) = getSetting(db, MAIL_ACCOUNT)?.ifEmpty { null }

/** The banks your accounts are with, as far as they send alerts by email. An SBI card's mail comes from SBI Card. */
suspend fun mailBanks(db: Db): List<Bank> = listAccounts(db).flatMap { a ->
  val b = matchBank(a.institution)
  listOfNotNull(b, if (b?.id == "sbi" && a.type == "credit_card") BANKS.find { it.id == "sbicard" } else null)
}.distinct().filter { mailDomains(it).isNotEmpty() }

/** One email a scan read: its `alert` as a message for buildCandidates when the rules could read a payment in it. */
class ScannedMail(val id: String, val subject: String, val date: Long, val text: String, val alert: RawSms?, val unread: Boolean)

class MailScan(val mails: List<ScannedMail>, val capped: Boolean) {
  val alerts get() = mails.mapNotNull { it.alert }
}

// Gmail allows 6,000 "units" a minute for each person, and one full email costs 60: 100 emails a minute. A little
// under that, counted across scans, so a second one right after the first doesn't run into the limit either.
private const val PER_MINUTE = 90
private const val MINUTE = 60_000L
private val sent = ArrayDeque<Long>()
private val turn = Mutex()

/** Waits until one more email may be asked for. `onWait`: when it goes on (SystemClock.elapsedRealtime), 0 = now. */
private suspend fun takeTurn(onWait: (Long) -> Unit) = turn.withLock {
  while (sent.isNotEmpty() && SystemClock.elapsedRealtime() - sent.first() >= MINUTE) sent.removeFirst()
  if (sent.size >= PER_MINUTE) {
    onWait(sent.first() + MINUTE)
    delay(sent.first() + MINUTE - SystemClock.elapsedRealtime())
    onWait(0)
    sent.removeFirst()
  }
  sent.addLast(SystemClock.elapsedRealtime())
}

private fun isQuota(e: GoogleError) = e.code == 429 || (e.code == 403 && "rateLimitExceeded" in e.message.orEmpty())

/** One request. When Gmail still says "slow down" (its limit clears within a minute) or has a hiccup, waits and tries again. */
private suspend fun get(url: HttpUrl): JSONObject {
  var waited = 0L
  var wait = 2000L
  while (true) {
    try {
      return JSONObject(gmail.fetch(url))
    } catch (e: GoogleError) {
      if (!(isQuota(e) || e.code >= 500) || waited > 90_000) throw e
      delay(wait)
      waited += wait
      wait = (wait * 2).coerceAtMost(20_000)
    }
  }
}

/** Emails read since the app started, so a scan that was stopped or failed picks up where it was. In memory only. */
private val readBefore = ConcurrentHashMap<String, Optional<ScannedMail>>()

/** Null when it isn't really from one of the banks: the search matches loosely, the address decides. */
private fun read(o: JSONObject): ScannedMail? {
  val m = mailOf(o)
  if (m == null || bankFromMail(m.from) == null) return null
  val alert = paymentText(m.subject, m.text)?.let { RawSms("$MAIL_ID${m.id}", m.from, it, m.date) }?.takeIf { parseSms(it) != null }
  // The start of the email is enough to see what it says; the rest is footers.
  val text = m.text.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n").take(1500)
  return ScannedMail(m.id, m.subject, m.date, text, alert, unread = alert == null && looksLikePayment(m))
}

/** How a scan is going: `total` 0 = still looking for the emails; `resumesAt` > 0 = waiting for Gmail's limit until then. */
data class MailProgress(val done: Int = 0, val total: Int = 0, val resumesAt: Long = 0) {
  /** Whole minutes still to wait for Gmail's limit, 0 when the rest fits in this one. */
  val minutesLeft get() = (total - done) / PER_MINUTE
}

// Gmail's own search does the filtering, so no other mail is ever downloaded, and most of the banks' promotions aren't
// either. Spam and bin are left out by default.
private const val ABOUT_MONEY = "{debited credited spent withdrawn transaction txn used purchase received refund deposited paid} -subject:statement"

suspend fun scanMail(db: Db, from: Long, to: Long?, onProgress: (MailProgress) -> Unit): MailScan = coroutineScope {
  val senders = mailBanks(db).flatMap(::mailDomains).distinct()
  if (senders.isEmpty()) throw Exception("NO_BANKS")
  onProgress(MailProgress())
  val q = "from:(${senders.joinToString(" OR ")}) $ABOUT_MONEY after:${from / 1000}" + if (to != null) " before:${to / 1000}" else ""
  val ids = mutableListOf<String>()
  var page = ""
  do {
    val json = get("$API/messages".toHttpUrl().newBuilder().addQueryParameter("q", q).addQueryParameter("maxResults", "$MAIL_LIMIT").apply { if (page.isNotEmpty()) addQueryParameter("pageToken", page) }.build())
    val a = json.optJSONArray("messages")
    for (i in 0 until (a?.length() ?: 0)) ids += a!!.getJSONObject(i).getString("id")
    page = json.optString("nextPageToken", "")
  } while (page.isNotEmpty() && ids.size < MAIL_LIMIT)
  val capped = page.isNotEmpty() || ids.size > MAIL_LIMIT

  // Already imported ones needn't be fetched again. Deleted ones are: the review offers them back.
  val have = db.all("SELECT sms_hash FROM transactions WHERE sms_hash IS NOT NULL AND deleted = 0").mapNotNull { it.str("sms_hash") }.toSet()
  val fresh = ids.take(MAIL_LIMIT).filter { smsHash(RawSms("$MAIL_ID$it", "", "", 0)) !in have }
  val done = AtomicInteger(fresh.count { readBefore.containsKey(it) })
  val gate = Semaphore(6)
  val resumesAt = AtomicLong()
  onProgress(MailProgress(done.get(), fresh.size))
  val results = fresh.map { id ->
    async(Dispatchers.Default) {
      (readBefore[id] ?: gate.withPermit {
        takeTurn { resumesAt.set(it); onProgress(MailProgress(done.get(), fresh.size, it)) }
        val o = get("$API/messages/$id?format=full".toHttpUrl())
        // One odd email mustn't lose the rest of the scan.
        val r = Optional.ofNullable(runCatching { read(o) }.getOrElse { ScannedMail(id, "An email in a format Pettagam can’t open", o.optLong("internalDate"), "", null, unread = true) })
        readBefore[id] = r
        onProgress(MailProgress(done.incrementAndGet(), fresh.size, resumesAt.get()))
        r
      }).orElse(null)
    }
  }.awaitAll()
  MailScan(results.filterNotNull().sortedByDescending { it.date }, capped)
}

/** A Gmail error in plain words. */
fun describeMailError(e: Throwable): String {
  val raw = e.message ?: e.toString()
  // The error only, never an email: Google's reason is what a plain sentence leaves out.
  if (BuildConfig.DEBUG) Log.w("Gmail", "${e.javaClass.simpleName}: ${raw.take(600)}\n" + e.stackTrace.take(6).joinToString("\n"))
  return when {
    raw == "NO_BANKS" -> "Set the bank on your accounts first. Pettagam only looks for emails from your own banks."
    describeSyncError(raw).offline -> "You’re offline. Connect to the internet and try again."
    "DEVELOPER_ERROR" in raw -> "Google sign-in isn’t set up for this build in Google Cloud."
    e is GoogleError && isQuota(e) -> "Gmail is asking apps to slow down. Wait a minute and try again: emails already read won’t be read twice."
    "SERVICE_DISABLED" in raw || "accessNotConfigured" in raw -> "The Gmail API is turned off for this app in Google Cloud. Turn it on there, wait a few minutes, and try again."
    "insufficient" in raw.lowercase() || "ACCESS_TOKEN_SCOPE" in raw -> "Gmail access wasn’t allowed. Connect again and tick the box to view your email messages."
    "SIGN_IN_REQUIRED" in raw || Regex("\\b401\\b").containsMatchIn(raw) -> "Google needs you to connect again. Open More → Gmail."
    else -> "Couldn’t read Gmail right now. Try again in a moment."
  }
}
