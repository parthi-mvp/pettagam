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
 *   price:  mfScheme Int, coinId String, npsScheme String, symbol String, livePrice Double, livePriceAt Long
 *   plan:   payout "cumulative"|"monthly"|"quarterly"|"yearly", schedule {amount, every 1|3|6|12, next, last?}, income {like schedule}, rateFrom Long, maturityAmount Double, info [{k, v}], purity "24K"|"22K"|"18K", taxSaver Boolean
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
  /** NPS scheme code, like SM008001. */
  var npsScheme: String? get() = str("npsScheme"); set(v) = put("npsScheme", v)
  var symbol: String? get() = str("symbol"); set(v) = put("symbol", v)
  var livePrice: Double? get() = num("livePrice"); set(v) = put("livePrice", v)
  var livePriceAt: Long? get() = num("livePriceAt")?.toLong(); set(v) = put("livePriceAt", v)

  // PlanDetails
  var payout: String? get() = str("payout"); set(v) = put("payout", v)
  private fun plan(k: String): Schedule? = (json.opt(k) as? JSONObject)?.let {
    val n = it.opt("next") as? Number ?: return null
    Schedule(it.optDouble("amount", 0.0), it.optDouble("every", 1.0).roundToInt(), n.toLong(), (it.opt("last") as? Number)?.toLong())
  }
  private fun putPlan(k: String, v: Schedule?) = put(k, v?.let { JSONObject().put("amount", it.amount).put("every", it.every).put("next", it.next).putOpt("last", it.last) })
  var schedule: Schedule? get() = plan("schedule"); set(v) = putPlan("schedule", v)
  /** What it pays out regularly (lib/Income.kt). */
  var income: Schedule? get() = plan("income"); set(v) = putPlan("income", v)
  /** PPF, SSY, EPF: the day the rate typed in took effect (lib/Rates.kt). */
  var rateFrom: Long? get() = num("rateFrom")?.toLong(); set(v) = put("rateFrom", v)
  /** What it pays at maturity, when the papers say (a policy, a bond); otherwise it's estimated from the rate. */
  var maturityAmount: Double? get() = num("maturityAmount"); set(v) = put("maturityAmount", v)
  /** Key details as the papers name them: "Policy number" to "1234". See detailLabels. */
  var info: List<Pair<String, String>>
    get() = infoOf(json.opt("info") as? JSONArray)
    set(v) = put("info", if (v.isEmpty()) null else infoJson(v))
  var purity: String? get() = str("purity"); set(v) = put("purity", v)
  var taxSaver: Boolean? get() = if (json.isNull("taxSaver")) null else json.opt("taxSaver") as? Boolean; set(v) = put("taxSaver", v)

  /** A separate copy (for form state). */
  fun copy() = Details(JSONObject(json.toString()))

  /** The column text. */
  override fun toString(): String = json.toString()
}

fun infoJson(v: List<Pair<String, String>>) = JSONArray(v.map { JSONObject().put("k", it.first).put("v", it.second) })
fun infoOf(a: JSONArray?): List<Pair<String, String>> =
  if (a == null) emptyList() else (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { it.optString("k") to it.optString("v") } }.filter { it.first.isNotBlank() && it.second.isNotBlank() }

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

val isInsurance = isOf("lic", "ulip")
/** Entry kind for money it pays out along the way (a survival benefit, interest credited). It's income: what was put in stays as it is. */
fun payoutKind(t: String) = if (usesRate(t) || t == "sgb") "interest" else "dividend"

private val KINDS = listOf(
  Choice("buy", "Buy"), Choice("contribution", "Installment / SIP"), Choice("sell", "Sell / Redeem"), Choice("payout", "Maturity / payout"), Choice("dividend", "Dividend"), Choice("interest", "Interest"),
)
private val BONUS = Choice("bonus", "Bonus shares")
private val SPLIT = Choice("split", "Split")
private val CHARGE = Choice("charge", "Units cut for charges")

/** The entries a type can have, in its own words. Any other kind it already has keeps its general name (kindLabel). */
fun kindsOf(t: String): List<Choice> = when (t) {
  "lic" -> listOf(Choice("contribution", "Premium"), Choice("dividend", "Payout received"), Choice("payout", "Maturity / surrender"))
  "ulip" -> listOf(Choice("contribution", "Premium"), Choice("sell", "Withdrawal"), CHARGE, Choice("payout", "Maturity / surrender"), Choice("dividend", "Payout received"))
  "nps" -> listOf(Choice("contribution", "Contribution"), Choice("sell", "Withdrawal"), CHARGE, Choice("dividend", "Pension received"))
  "apy" -> listOf(Choice("contribution", "Contribution"), Choice("dividend", "Pension received"), Choice("payout", "Money back"))
  "real_estate" -> listOf(Choice("buy", "Bought / cost added"), Choice("dividend", "Rent received"), Choice("payout", "Sale"))
  "reit", "invit" -> listOf(KINDS[0], KINDS[2], KINDS[4], KINDS[5], Choice("payout", "Capital returned"), BONUS, SPLIT)
  "stock", "us_stock", "esop", "etf" -> KINDS + BONUS + SPLIT
  else -> KINDS
}

fun kindLabel(t: String, kind: String) = (kindsOf(t) + KINDS + BONUS + SPLIT + CHARGE + Choice("valuation", "Value update")).find { it.value == kind }?.label ?: kind

/** Entries that change the units and move no money. A split's `units` is how many new shares each old one became. */
val UNIT_KINDS = setOf("bonus", "split", "charge")

val usesUnits = isOf("stock", "mutual_fund", "gold", "crypto", "etf", "reit", "invit", "us_stock", "esop", "digital_gold", "sgb", "silver", "nps", "ulip", "bond")
/** Quantity is in grams, not units. */
val usesGrams = isOf("gold", "digital_gold", "silver")
val usesRate = isOf("fd", "rd", "ppf", "epf", "bond", "corporate_fd", "po_td", "po_mis", "nsc", "kvp", "scss", "ssy")
val usesMaturity = isOf("fd", "rd", "bond", "chit", "ppf", "corporate_fd", "po_td", "po_mis", "nsc", "kvp", "scss", "ssy", "sgb", "lic", "ulip")
/** Lump sum compounding quarterly: gets the "≈ value today" estimate. */
val isFdLike = isOf("fd", "corporate_fd")

/** How each type's interest grows, for its live estimate (lib/Holding.kt). Pay-out schemes stay at principal: the post office pays a time deposit's interest every year, and what's left there earns nothing. */
fun compoundingOf(t: String): Compounding? =
  if (isOf("fd", "corporate_fd", "rd")(t)) "quarterly" else if (isOf("ppf", "epf", "ssy", "nsc", "kvp")(t)) "yearly" else null

// ---- Per-type plan details (stored in investments.details next to the price link) ----

/** FD-like interest: kept and compounded (cumulative), or paid out to your bank. */
val PAYOUTS = listOf(
  Choice("cumulative", "At maturity"),
  Choice("monthly", "Monthly"),
  Choice("quarterly", "Quarterly"),
  Choice("yearly", "Yearly"),
)

val hasPayoutMode = isOf("fd", "corporate_fd")
val hasPurity = isOf("gold", "silver")
fun puritiesOf(t: String) = if (t == "silver") listOf("999", "925") else listOf("24K", "22K", "18K")
/** Share of pure metal: what a gram is worth next to the pure price. */
fun purityFactor(p: String?): Double = when (p) { "22K" -> 22 / 24.0; "18K" -> 0.75; "925" -> 0.925; else -> 1.0 }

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

/** The key details worth keeping for each type. Others a document shows are kept as well, under their own names. */
fun detailLabels(t: String): List<String> = when (t) {
  "lic", "ulip" -> listOf("Policy number", "Life cover", "Policy term", "Premium term")
  "mutual_fund" -> listOf("Folio number")
  "stock", "etf", "reit", "invit", "us_stock", "esop" -> listOf("Demat account")
  "bond" -> listOf("ISIN", "Face value")
  "sgb" -> listOf("ISIN")
  "real_estate" -> listOf("Stamp duty and fees", "Tenant")
  "epf" -> listOf("UAN")
  "nps" -> listOf("PRAN", "Tier")
  "apy" -> listOf("PRAN", "Pension chosen")
  "ppf", "ssy", "scss", "po_mis" -> listOf("Account number")
  "gold", "silver" -> listOf("Making charges", "Bill number")
  "chit" -> emptyList()
  else -> listOf("Receipt number")
}

/** PPF / SSY close for the year without this much paid in by 31 March. */
fun yearlyMinimum(t: String): Double? = if (t == "ppf") 500.0 else if (t == "ssy") 250.0 else null

/** The interest growth to use: FD-like deposits that pay interest out don't compound. */
fun compoundingFor(inv: Investment): Compounding? {
  val payout = parseDetails(inv).payout
  if (hasPayoutMode(inv.type) && !payout.isNullOrEmpty() && payout != "cumulative") return "none"
  return compoundingOf(inv.type)
}
