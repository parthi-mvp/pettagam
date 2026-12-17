package com.pettagam.app.invest

import com.pettagam.app.db.Db
import com.pettagam.app.db.EntryInput
import com.pettagam.app.db.Investment
import com.pettagam.app.db.getInvestment
import com.pettagam.app.db.holdingOf
import com.pettagam.app.db.int
import com.pettagam.app.db.investmentEntryOf
import com.pettagam.app.db.investmentOf
import com.pettagam.app.db.listInvestmentEntries
import com.pettagam.app.db.listInvestments
import com.pettagam.app.db.recomputeInvested
import com.pettagam.app.db.save
import com.pettagam.app.db.saveEntry
import com.pettagam.app.db.setSetting
import com.pettagam.app.lib.Details
import com.pettagam.app.lib.Flow
import com.pettagam.app.lib.calendarOf
import com.pettagam.app.lib.holding
import com.pettagam.app.lib.localTime
import com.pettagam.app.lib.parseDate
import com.pettagam.app.lib.parseDetails
import com.pettagam.app.security.SecureStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.max

/*
 * Zerodha holdings through Kite Connect's free Personal plan, straight from the phone. The API key and secret are the
 * person's own (typed in, kept in SecureStore, never synced). Only GET calls for holdings: no orders.
 * Zerodha ends every session at 6 AM, so they sign in again on a day they want fresh numbers.
 */

const val KITE_REDIRECT = "https://127.0.0.1"
const val KITE_AT = "kite_at"
private const val KEY = "kite_key"
private const val SECRET = "kite_secret"
private const val TOKEN = "kite_token"
private const val USER = "kite_user"

class KiteError(val type: String, message: String) : Exception(message)

/** One holding as Kite reports it. `kind`: "eq" (demat) | "mf" (Coin). */
data class KiteHolding(val kind: String, val isin: String, val name: String, val units: Double, val cost: Double, val price: Double, val priceAt: Long)

fun hasKiteKeys() = SecureStore.getItem(KEY) != null && SecureStore.getItem(SECRET) != null
fun kiteSignedIn() = SecureStore.getItem(TOKEN) != null

fun saveKiteKeys(key: String, secret: String) {
  SecureStore.deleteItem(TOKEN)
  SecureStore.setItem(KEY, key)
  SecureStore.setItem(SECRET, secret)
}

fun disconnectKite() = listOf(KEY, SECRET, TOKEN, USER).forEach(SecureStore::deleteItem)

fun kiteLoginUrl() = "https://kite.zerodha.com/connect/login".toHttpUrl().newBuilder()
  .addQueryParameter("v", "3").addQueryParameter("api_key", SecureStore.getItem(KEY)).build().toString()

internal fun kiteChecksum(key: String, requestToken: String, secret: String) =
  MessageDigest.getInstance("SHA-256").digest((key + requestToken + secret).toByteArray()).joinToString("") { "%02x".format(it) }

private suspend fun call(req: Request.Builder): Any = withContext(Dispatchers.IO) {
  http.newCall(req.header("X-Kite-Version", "3").build()).execute().use { res ->
    val json = runCatching { JSONObject(res.body.string()) }.getOrNull()
    if (!res.isSuccessful || json?.optString("status") != "success") {
      throw KiteError(json?.optString("error_type") ?: "", json?.optString("message")?.ifEmpty { null } ?: "Kite answered ${res.code}")
    }
    json.get("data")
  }
}

/** Trade the login's one-time request token for today's session. */
suspend fun finishKiteLogin(requestToken: String) {
  val key = SecureStore.getItem(KEY) ?: throw KiteError("", "Enter your API key first")
  val secret = SecureStore.getItem(SECRET) ?: throw KiteError("", "Enter your API secret first")
  val form = FormBody.Builder().add("api_key", key).add("request_token", requestToken).add("checksum", kiteChecksum(key, requestToken, secret)).build()
  val data = call(Request.Builder().url("https://api.kite.trade/session/token").post(form)) as JSONObject
  SecureStore.setItem(USER, data.getString("user_id"))
  SecureStore.setItem(TOKEN, data.getString("access_token"))
}

private suspend fun get(path: String): JSONArray {
  val auth = "token ${SecureStore.getItem(KEY)}:${SecureStore.getItem(TOKEN)}"
  return call(Request.Builder().url("https://api.kite.trade$path").header("Authorization", auth)) as JSONArray
}

private fun today(now: Long) = calendarOf(now).let { localTime(it.get(Calendar.YEAR), it.get(Calendar.MONTH), it.get(Calendar.DAY_OF_MONTH)) }

/** Throws on a missing field: a half-read list must never look like a sale. */
internal fun parseKite(kind: String, a: JSONArray, now: Long): List<KiteHolding> =
  (0 until a.length()).map { a.getJSONObject(it) }.map { o ->
    val mf = kind == "mf"
    // Bought yesterday (T+1) and pledged units are still yours, but Kite counts them apart.
    // shortcut: margin-funded (MTF) shares are left out, they're partly Zerodha's money; add `mtf` when loans against them are tracked.
    val units = o.getDouble("quantity") + if (mf) o.optDouble("pledged_quantity", 0.0) else o.getDouble("t1_quantity") + o.optDouble("collateral_quantity", 0.0)
    KiteHolding(
      kind, o.getString(if (mf) "tradingsymbol" else "isin"), o.getString(if (mf) "fund" else "tradingsymbol"),
      units, units * o.getDouble("average_price"), o.optDouble("last_price", 0.0),
      (if (mf) parseDate(o.optString("last_price_date").take(10)) else null) ?: today(now),
    )
  }.groupBy { it.isin }.values.map { l -> l[0].copy(units = l.sumOf { it.units }, cost = l.sumOf { it.cost }) } // one fund in two folios

private fun typeOf(h: KiteHolding) = when {
  h.kind == "mf" -> "mutual_fund"
  h.name.startsWith("SGB") -> "sgb"
  h.isin.startsWith("INF") -> "etf" // INF = a fund's units, here held like a share
  else -> "stock"
}

/**
 * Bring investments in line with Kite's list of one `kind`. Kite gives totals, not trades, so a change in units becomes
 * a buy (cost: the rise in total cost) or a sell (at Kite's last price, an estimate) dated today. Entries already there are
 * never touched, so corrected ones stay. Ids come from the Zerodha user and ISIN, the same on every phone.
 */
internal suspend fun applyKite(db: Db, user: String, kind: String, list: List<KiteHolding>, now: Long): Int {
  val prefix = "kite-$user-"
  for (h in list) {
    val id = prefix + h.isin
    val row = db.first("SELECT deleted FROM investments WHERE id = ?", listOf(id))
    if (row?.int("deleted") == 1) continue // deleted here on purpose
    if (row == null) {
      if (h.units <= 0) continue
      save(db, Investment(id = id, type = typeOf(h), name = h.name, institution = "Zerodha", startDate = null, details = Details().apply { json.put("kite", kind) }.toString()))
    }
    matchUnits(db, getInvestment(db, id)!!, h.units, h.cost, h.price, now)
    val inv = getInvestment(db, id)!!
    // A fund linked to its daily NAV keeps that: it needs no sign-in.
    if (h.price > 0 && parseDetails(inv).mfScheme == null) setPrice(db, inv, h.price, h.priceAt)
  }
  // Gone from Kite = sold. shortcut: an empty list is taken as a glitch, so selling the very last holding is entered by hand.
  if (list.isNotEmpty()) {
    val isins = list.map { prefix + it.isin }.toSet()
    for (inv in listInvestments(db)) {
      if (inv.id.startsWith(prefix) && inv.id !in isins && parseDetails(inv).json.optString("kite") == kind) matchUnits(db, inv, 0.0, 0.0, 0.0, now)
    }
  }
  return list.size
}

/** Kite holdings deleted in the app, which syncs skip. */
suspend fun deletedKite(db: Db): List<Investment> =
  db.all("SELECT * FROM investments WHERE deleted = 1 AND id LIKE 'kite-%' ORDER BY name").map(::investmentOf)

/** Undo deleting a Kite holding, with the entries that went with it: they carry the same delete clock, one removed earlier doesn't. */
suspend fun restoreKite(db: Db, inv: Investment) = lock.withLock {
  val entries = db.all(
    """SELECT e.* FROM investment_entries e
       JOIN field_clock ec ON ec.tbl = 'investment_entries' AND ec.row_id = e.id AND ec.col = 'deleted'
       JOIN field_clock ic ON ic.tbl = 'investments' AND ic.row_id = e.investment_id AND ic.col = 'deleted'
       WHERE e.investment_id = ? AND e.deleted = 1 AND ec.hlc = ic.hlc""",
    listOf(inv.id),
  ).map(::investmentEntryOf)
  for (e in entries) save(db, e, silent = true) // save() clears the deleted mark
  save(db, inv)
  recomputeInvested(db, inv.id)
}

private suspend fun matchUnits(db: Db, inv: Investment, units: Double, cost: Double, price: Double, now: Long) {
  val entries = listInvestmentEntries(db, inv.id)
  val had = holding(entries.map { Flow(it.kind, it.date, it.amount, it.units) }, units = true, now = now)
  val held = had.units ?: 0.0
  val diff = units - held
  if (abs(diff) < 0.0005) return
  // Numbered by every entry ever made, deleted ones too: never reuses an id, and two phones seeing the same change make one entry.
  val n = db.first("SELECT COUNT(*) AS n FROM investment_entries WHERE investment_id = ?", listOf(inv.id))!!.int("n")
  val sellAt = if (price > 0) price else holdingOf(inv, entries, now).price ?: 0.0
  val (kind, amount, note) =
    if (diff > 0) Triple("buy", max(0.0, cost - had.invested), if (entries.isEmpty()) "From Kite, at your average price" else "From Kite")
    else Triple("sell", -diff * sellAt, "From Kite, amount estimated")
  saveEntry(db, inv, EntryInput("${inv.id}-$n", kind, now, Math.round(amount * 100) / 100.0, abs(diff), note, null))
}

private val lock = Mutex()

/** Read both lists and apply them. Null when not signed in. Throws when Kite can't be read; an ended session also signs out. */
suspend fun syncKite(db: Db): Int? = lock.withLock {
  val user = SecureStore.getItem(USER)
  if (user == null || !kiteSignedIn()) return null
  try {
    val now = System.currentTimeMillis()
    val stocks = parseKite("eq", get("/portfolio/holdings"), now)
    val funds = parseKite("mf", get("/mf/holdings"), now)
    val n = applyKite(db, user, "eq", stocks, now) + applyKite(db, user, "mf", funds, now)
    setSetting(db, KITE_AT, now.toString())
    n
  } catch (e: KiteError) {
    if (e.type == "TokenException") SecureStore.deleteItem(TOKEN)
    throw e
  }
}
