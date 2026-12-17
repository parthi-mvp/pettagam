package com.pettagam.app.invest

import android.net.Uri
import com.pettagam.app.App
import com.pettagam.app.db.Db
import com.pettagam.app.db.Investment
import com.pettagam.app.db.getInvestment
import com.pettagam.app.db.getSetting
import com.pettagam.app.db.listInvestments
import com.pettagam.app.db.recomputeInvested
import com.pettagam.app.db.save
import com.pettagam.app.db.setSetting
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.util.Calendar
import java.util.concurrent.TimeUnit

/*
 * Market prices, fetched from the phone (no server of ours). Only the fund code or coin id is sent,
 * never amounts or holdings.
 *  - Mutual funds: mfapi.in, a free JSON view of AMFI's official daily NAV (end of day).
 *  - Crypto: CoinGecko's public API, in rupees.
 *  - NPS: npsnav.in, a free JSON view of the daily NAVs.
 *  - Zerodha holdings: the person's own Kite sign-in (Kite.kt).
 * Other stocks and gold have no free official source, so their price is entered by hand.
 */

/** Look again at most this often (NAV changes once a day; crypto more often, but this isn't a trading app). */
private const val EVERY_MS = 30 * 60_000L

internal val http = OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).build()

private suspend fun getJson(url: String): Any = withContext(Dispatchers.IO) {
  http.newCall(Request.Builder().url(url).header("Accept", "application/json").build()).execute().use { res ->
    if (!res.isSuccessful) throw Exception("Price lookup ${res.code}")
    JSONTokener(res.body.string()).nextValue()
  }
}

data class FundMatch(val code: Int, val name: String)

suspend fun searchFunds(q: String): List<FundMatch> {
  val a = getJson("https://api.mfapi.in/mf/search?q=${Uri.encode(q)}") as JSONArray
  return (0 until minOf(a.length(), 30)).map { a.getJSONObject(it).let { x -> FundMatch(x.getInt("schemeCode"), x.getString("schemeName")) } }
}

data class NpsMatch(val code: String, val name: String)

private val NPS_WORDS = Regex("[^a-z0-9]+")

/** Every word typed must start a word of the scheme's name; one letter ("E", "I") must be the whole word. */
internal fun npsMatches(q: String, name: String): Boolean {
  val words = name.lowercase().split(NPS_WORDS)
  return q.lowercase().split(NPS_WORDS).filter { it.isNotEmpty() }.all { w -> words.any { if (w.length < 3) it == w else it.startsWith(w) } }
}

private val NPS_PADDING = Regex("""^NPS TRUST\s*-?\s*A/C\s*-?\s*|\b(?:PENSION FUNDS?|MANAGEMENT|PRIVATE|LIMITED|LTD|COMPANY)\b\.?""", RegexOption.IGNORE_CASE)

/** "NPS TRUST- A/C HDFC PENSION FUND MANAGEMENT LIMITED SCHEME E - TIER I POP" → "HDFC SCHEME E - TIER I POP": what tells schemes apart, up front. */
internal fun npsName(s: String) = s.replace(NPS_PADDING, " ").replace(Regex("\\s+"), " ").trim()

suspend fun searchNps(q: String): List<NpsMatch> {
  val a = (getJson("https://npsnav.in/api/schemes") as JSONObject).getJSONArray("data") // the whole list: nothing typed is sent
  return (0 until a.length()).map { a.getJSONArray(it).let { s -> NpsMatch(s.getString(0), npsName(s.getString(1))) } }.filter { npsMatches(q, it.name) }.take(30)
}

private suspend fun npsNav(code: String): Nav? {
  val r = getJson("https://npsnav.in/api/detailed/${Uri.encode(code)}") as JSONObject
  val price = r.optString("NAV").toDoubleOrNull() ?: return null
  return if (price > 0) Nav(price, navDate(r.getString("Last Updated"))) else null
}

data class CoinMatch(val id: String, val name: String, val symbol: String)

suspend fun searchCoins(q: String): List<CoinMatch> {
  val a = (getJson("https://api.coingecko.com/api/v3/search?query=${Uri.encode(q)}") as JSONObject).getJSONArray("coins")
  return (0 until minOf(a.length(), 20)).map { a.getJSONObject(it).let { c -> CoinMatch(c.getString("id"), c.getString("name"), c.getString("symbol")) } }
}

/** "05-11-2026" → that day's local midnight. */
private fun navDate(s: String): Long {
  val (d, m, y) = s.split("-").map { it.toInt() }
  return Calendar.getInstance().apply { clear(); set(y, m - 1, d) }.timeInMillis
}

private data class Nav(val price: Double, val at: Long)

private suspend fun fundNav(code: Long): Nav? {
  val r = getJson("https://api.mfapi.in/mf/$code/latest") as JSONObject
  val row = r.optJSONArray("data")?.optJSONObject(0) ?: return null
  val price = row.optString("nav").toDoubleOrNull() ?: Double.NaN
  return if (price > 0) Nav(price, navDate(row.getString("date"))) else null
}

private suspend fun coinPrices(ids: List<String>): Map<String, Double> {
  if (ids.isEmpty()) return emptyMap()
  val r = getJson("https://api.coingecko.com/api/v3/simple/price?ids=${ids.joinToString(",") { Uri.encode(it) }}&vs_currencies=inr") as JSONObject
  return r.keys().asSequence().mapNotNull { id -> r.optJSONObject(id)?.optDouble("inr")?.takeIf { !it.isNaN() && it != 0.0 }?.let { id to it } }.toMap()
}

/** The investment's details JSON (price link and plan fields together), {} when missing or unreadable. */
private fun details(inv: Investment) = runCatching { JSONObject(inv.details ?: "{}") }.getOrDefault(JSONObject())

/** PriceLink.mfScheme, when set (a number in the JSON). */
private fun mfScheme(d: JSONObject) = d.optLong("mfScheme", 0L).takeIf { it != 0L }
private fun npsScheme(d: JSONObject) = d.optString("npsScheme", "").ifEmpty { null }
private fun coinId(d: JSONObject) = d.optString("coinId", "").ifEmpty { null }

/** Its price comes from Kite, which needs a sign-in. */
fun pricedByKite(inv: Investment) = details(inv).let { it.has("kite") && mfScheme(it) == null }

/** Whether this investment's price can be looked up. */
fun hasLivePrice(inv: Investment) = details(inv).let { mfScheme(it) != null || coinId(it) != null || npsScheme(it) != null || it.has("kite") }

/** Fetching takes a while: the investment is read again, so an edit or a delete made meanwhile stays. */
internal suspend fun setPrice(db: Db, id: String, price: Double, at: Long, same: (Investment) -> Boolean = { true }) {
  val inv = getInvestment(db, id)?.takeIf { it.deleted == 0 && same(it) } ?: return
  val link = details(inv)
  if (link.has("livePrice") && link.optDouble("livePrice") == price && link.has("livePriceAt") && link.optLong("livePriceAt") == at) return
  save(db, inv.copy(details = link.put("livePrice", price).put("livePriceAt", at).toString()), silent = true)
  recomputeInvested(db, inv.id)
}

private var running: Deferred<Int>? = null

/**
 * Fetch prices for every linked fund and coin, and Kite's holdings, and revalue them. At most every 30 minutes unless
 * `force`; offline or a failed lookup leaves the last price in place. Returns how many were updated.
 */
suspend fun refreshPrices(db: Db, force: Boolean = false): Int {
  val job = synchronized(App) {
    running ?: App.scope.async {
      try {
        val last = getSetting(db, "prices_at")?.toLongOrNull() ?: 0
        if (!force && System.currentTimeMillis() - last < EVERY_MS) return@async 0
        val all = listInvestments(db).filter(::hasLivePrice)
        var n = 0
        for (inv in all.filter { mfScheme(details(it)) != null }) {
          val nav = try { fundNav(mfScheme(details(inv))!!) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
          if (nav != null) {
            setPrice(db, inv.id, nav.price, nav.at) { mfScheme(details(it)) == mfScheme(details(inv)) }
            n++
          }
        }
        for (inv in all) {
          val code = npsScheme(details(inv)) ?: continue
          val nav = try { npsNav(code) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
          if (nav != null) {
            setPrice(db, inv.id, nav.price, nav.at) { npsScheme(details(it)) == code }
            n++
          }
        }
        val coins = all.filter { coinId(details(it)) != null }
        val prices = try { coinPrices(coins.map { coinId(details(it))!! }.distinct()) } catch (e: CancellationException) { throw e } catch (e: Exception) { emptyMap() }
        for (inv in coins) {
          val p = prices[coinId(details(inv))]
          if (p != null) {
            setPrice(db, inv.id, p, System.currentTimeMillis()) { coinId(details(it)) == coinId(details(inv)) }
            n++
          }
        }
        n += try { syncKite(db) ?: 0 } catch (e: CancellationException) { throw e } catch (e: Exception) { 0 }
        setSetting(db, "prices_at", System.currentTimeMillis().toString())
        n
      } finally {
        synchronized(App) { running = null }
      }
    }.also { running = it }
  }
  return job.await()
}
