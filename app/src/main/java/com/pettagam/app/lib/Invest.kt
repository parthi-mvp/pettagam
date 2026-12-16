package com.pettagam.app.lib

import com.pettagam.app.db.Investment
import com.pettagam.app.ui.Choice
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/*
 * investments.details: one JSON object per investment, shared by every "shape" the Expo app reads from it
 * (ChitDetails, PriceLink, PlanDetails are views of the same object). parseDetails(inv) wraps it in a
 * Details: typed properties over the JSON, so keys this version doesn't know (a newer Expo build's) survive.
 *
 * Read:   val d = parseDetails(inv); d.livePrice; d.chitValue; d.auctions; d.schedule; d.payout …
 * Write:  val d = parseDetails(inv); d.livePrice = 123.4; d.livePriceAt = now; d.mfScheme = null  // null removes the key
 *         save(db, inv.copy(details = d.toString()))
 * New:    ChitDetails().apply { chitValue = 100000.0; months = 20 }   (ChitDetails / PriceLink / PlanDetails = Details)
 *
 * Keys and types (same JSON as the Expo app):
 *   chit:   chitValue Double, months Int, installment Double, members Int, commissionPct Double, gstPct Double,
 *           auctions [{m Int, discount Double}], wonMonth Int?
 *   price:  mfScheme Int, coinId String, symbol String, livePrice Double, livePriceAt Long
 *   plan:   payout "cumulative"|"monthly"|"quarterly"|"yearly", schedule {amount, every 1|3|6|12, next}, purity "24K"|"22K"|"18K", taxSaver Boolean
 */
class Details(val json: JSONObject = JSONObject()) {
  private fun num(k: String): Double? = if (json.isNull(k)) null else (json.opt(k) as? Number)?.toDouble()
  private fun int(k: String): Int? = num(k)?.roundToInt()
  private fun str(k: String): String? = if (json.isNull(k)) null else json.opt(k) as? String
  private fun put(k: String, v: Any?) {
    if (v == null) json.remove(k) else json.put(k, v)
  }

  // ChitDetails
  var chitValue: Double? get() = num("chitValue"); set(v) = put("chitValue", v)
  var months: Int? get() = int("months"); set(v) = put("months", v)
  /** Full monthly subscription before dividend. */
  var installment: Double? get() = num("installment"); set(v) = put("installment", v)
  /** Defaults to months. */
  var members: Int? get() = int("members"); set(v) = put("members", v)
  var commissionPct: Double? get() = num("commissionPct"); set(v) = put("commissionPct", v)
  var gstPct: Double? get() = num("gstPct"); set(v) = put("gstPct", v)
  /** Discount per month, from the company's monthly statement. */
  var auctions: List<ChitAuction>?
    get() = (json.opt("auctions") as? JSONArray)?.let { a ->
      (0 until a.length()).mapNotNull { i -> (a.opt(i) as? JSONObject)?.let { ChitAuction(it.optDouble("m", 0.0).roundToInt(), it.optDouble("discount", 0.0)) } }
    }
    set(v) = put("auctions", v?.let { l -> JSONArray(l.map { JSONObject().put("m", it.m).put("discount", it.discount) }) })
  /** Month this member took the prize. */
  var wonMonth: Int? get() = int("wonMonth"); set(v) = put("wonMonth", v)

  // PriceLink: market price lookups this app can make (invest/Prices.kt).
  var mfScheme: Int? get() = int("mfScheme"); set(v) = put("mfScheme", v)
  var coinId: String? get() = str("coinId"); set(v) = put("coinId", v)
  var symbol: String? get() = str("symbol"); set(v) = put("symbol", v)
  var livePrice: Double? get() = num("livePrice"); set(v) = put("livePrice", v)
  var livePriceAt: Long? get() = num("livePriceAt")?.toLong(); set(v) = put("livePriceAt", v)

  // PlanDetails
  var payout: String? get() = str("payout"); set(v) = put("payout", v)
  var schedule: Schedule?
    get() = (json.opt("schedule") as? JSONObject)?.let {
      val n = it.opt("next") as? Number ?: return null
      Schedule(it.optDouble("amount", 0.0), it.optDouble("every", 1.0).roundToInt(), n.toLong())
    }
    set(v) = put("schedule", v?.let { JSONObject().put("amount", it.amount).put("every", it.every).put("next", it.next) })
  var purity: String? get() = str("purity"); set(v) = put("purity", v)
  var taxSaver: Boolean? get() = if (json.isNull("taxSaver")) null else json.opt("taxSaver") as? Boolean; set(v) = put("taxSaver", v)

  /** A separate copy (for form state). */
  fun copy() = Details(JSONObject(json.toString()))

  /** The column text. */
  override fun toString(): String = json.toString()
}

typealias ChitDetails = Details
typealias PriceLink = Details
typealias PlanDetails = Details

/** The details column as a Details ({} when empty or not JSON). */
fun parseDetails(details: String?): Details =
  try {
    Details(if (details.isNullOrEmpty()) JSONObject() else JSONObject(details))
  } catch (e: Exception) {
    Details()
  }

fun parseDetails(inv: Investment): Details = parseDetails(inv.details)

/** FD value today with quarterly compounding (typical for Indian bank FDs). */
fun fdAccruedValue(principal: Double, ratePct: Double, startMs: Long, now: Long = System.currentTimeMillis(), maturityMs: Long? = null): Double {
  val end = if (maturityMs != null && maturityMs != 0L) min(now, maturityMs) else now
  val years = max(0.0, (end - startMs) / (365.25 * 86_400_000))
  return principal * (1 + ratePct / 100 / 4).pow(4 * years)
}

private fun isOf(vararg types: String): (String) -> Boolean = { it in types }

/** Paid in instalments: RD, chit, provident funds, pensions, premiums. */
private val CONTRIBUTION = isOf("rd", "chit", "ppf", "epf", "nps", "ssy", "apy", "lic", "ulip")

/** Entry kind that represents putting money in, per investment type. */
fun defaultInflowKind(t: String) = if (CONTRIBUTION(t)) "contribution" else "buy"

val usesUnits = isOf("stock", "mutual_fund", "gold", "crypto", "etf", "reit", "invit", "us_stock", "esop", "digital_gold", "sgb", "silver")
/** Quantity is in grams, not units. */
val usesGrams = isOf("gold", "digital_gold", "silver")
val usesRate = isOf("fd", "rd", "ppf", "epf", "bond", "corporate_fd", "po_td", "po_mis", "nsc", "kvp", "scss", "ssy")
val usesMaturity = isOf("fd", "rd", "bond", "chit", "ppf", "corporate_fd", "po_td", "po_mis", "nsc", "kvp", "scss", "ssy", "sgb", "lic", "ulip")
/** Lump sum compounding quarterly: gets the "≈ value today" estimate. */
val isFdLike = isOf("fd", "corporate_fd", "po_td")

/** How each type's interest grows, for its live estimate (lib/Holding.kt). Pay-out schemes stay at principal. */
fun compoundingOf(t: String): Compounding? =
  if (isOf("fd", "corporate_fd", "po_td", "rd")(t)) "quarterly" else if (isOf("ppf", "epf", "ssy", "nsc", "kvp")(t)) "yearly" else null

// ---- Per-type plan details (stored in investments.details next to the price link) ----

/** FD-like interest: kept and compounded (cumulative), or paid out to your bank. */
val PAYOUTS = listOf(
  Choice("cumulative", "At maturity"),
  Choice("monthly", "Monthly"),
  Choice("quarterly", "Quarterly"),
  Choice("yearly", "Yearly"),
)

val hasPayoutMode = isOf("fd", "corporate_fd", "po_td")
val hasPurity = isOf("gold")

/** The regular payment a type has ("SIP", "Premium"…) and how often it can be, in months. */
data class ScheduleOf(val label: String, val every: List<Int>)

private val SCHEDULE: Map<String, ScheduleOf> = mapOf(
  "rd" to ScheduleOf("Monthly installment", listOf(1)),
  "mutual_fund" to ScheduleOf("SIP", listOf(1, 3)),
  "etf" to ScheduleOf("SIP", listOf(1)),
  "digital_gold" to ScheduleOf("SIP", listOf(1)),
  "lic" to ScheduleOf("Premium", listOf(1, 3, 6, 12)),
  "ulip" to ScheduleOf("Premium", listOf(1, 3, 6, 12)),
  "apy" to ScheduleOf("Contribution", listOf(1, 3, 6)),
  "nps" to ScheduleOf("Contribution", listOf(1, 12)),
  "ppf" to ScheduleOf("Regular deposit", listOf(1, 12)),
  "ssy" to ScheduleOf("Regular deposit", listOf(1, 12)),
)

/** "SIP", "Premium"…: the regular payment this type has, and how often it can be. */
fun scheduleOf(t: String) = SCHEDULE[t]

val EVERY_LABEL: Map<Int, String> = mapOf(1 to "Monthly", 3 to "Quarterly", 6 to "Half-yearly", 12 to "Yearly")

data class TaxSaverOf(val label: String, val years: Int)

/** Tax-saving variants and their lock-in: 5-year tax-saver FD, ELSS fund (3 years per installment). */
fun taxSaverOf(t: String) =
  if (t == "fd") TaxSaverOf("Tax-saver FD (5-year lock-in, 80C)", 5) else if (t == "mutual_fund") TaxSaverOf("ELSS tax saver (3-year lock-in, 80C)", 3) else null

/** PPF / SSY close for the year without this much paid in by 31 March. */
fun yearlyMinimum(t: String): Double? = if (t == "ppf") 500.0 else if (t == "ssy") 250.0 else null

/** The interest growth to use: FD-like deposits that pay interest out don't compound. */
fun compoundingFor(inv: Investment): Compounding? {
  val payout = parseDetails(inv).payout
  if (hasPayoutMode(inv.type) && !payout.isNullOrEmpty() && payout != "cumulative") return "none"
  return compoundingOf(inv.type)
}
