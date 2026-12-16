package com.pettagam.app.invest

import android.net.Uri
import com.pettagam.app.App
import com.pettagam.app.db.Db
import com.pettagam.app.db.Investment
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
 * Stocks and gold have no free official source, so their price is entered by hand.
 */

/** Look again at most this often (NAV changes once a day; crypto more often, but this isn't a trading app). */
private const val EVERY_MS = 30 * 60_000L

private val http = OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).build()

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
private fun coinId(d: JSONObject) = d.optString("coinId", "").ifEmpty { null }

/** Whether this investment's price can be looked up. */
fun hasLivePrice(inv: Investment) = details(inv).let { mfScheme(it) != null || coinId(it) != null }

private suspend fun setPrice(db: Db, inv: Investment, price: Double, at: Long) {
  val link = details(inv)
  if (link.has("livePrice") && link.optDouble("livePrice") == price && link.has("livePriceAt") && link.optLong("livePriceAt") == at) return
  save(db, inv.copy(details = link.put("livePrice", price).put("livePriceAt", at).toString()), silent = true)
  recomputeInvested(db, inv.id)
}

private var running: Deferred<Int>? = null

/**
 * Fetch prices for every linked fund and coin and revalue them. At most every 30 minutes unless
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
            setPrice(db, inv, nav.price, nav.at)
            n++
          }
        }
        val coins = all.filter { coinId(details(it)) != null }
        val prices = try { coinPrices(coins.map { coinId(details(it))!! }.distinct()) } catch (e: CancellationException) { throw e } catch (e: Exception) { emptyMap() }
        for (inv in coins) {
          val p = prices[coinId(details(inv))]
          if (p != null) {
            setPrice(db, inv, p, System.currentTimeMillis())
            n++
          }
        }
        setSetting(db, "prices_at", System.currentTimeMillis().toString())
        n
      } finally {
        synchronized(App) { running = null }
      }
    }.also { running = it }
  }
  return job.await()
}
