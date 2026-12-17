package com.pettagam.app.lib

import com.pettagam.app.db.TxnRow
import com.pettagam.app.db.Vehicle

// The garage: a vehicle's papers and what it costs (tested in GarageTest).

/** A date to keep for a vehicle. `months`: how long a renewal usually lasts, offered as the next date. `category`: what paying for it usually is. */
enum class Paper(val label: String, val icon: String, val months: Int, val category: String) {
  Insurance("Insurance", "ms:health_and_safety", 12, "Insurance"),
  ThirdParty("Third-party insurance", "ms:health_and_safety", 12, "Insurance"),
  Puc("PUC", "ms:eco", 12, "Fuel & Transport"),
  Service("Service", "ms:build", 12, "Fuel & Transport"),
  Rc("RC", "ms:badge", 60, "Taxes"),
  Tax("Road tax", "ms:add_road", 12, "Taxes"),
}

fun Vehicle.until(p: Paper): Long? = when (p) {
  Paper.Insurance -> insuranceUntil
  Paper.ThirdParty -> thirdPartyUntil
  Paper.Puc -> pucUntil
  Paper.Service -> serviceOn
  Paper.Rc -> rcUntil
  Paper.Tax -> taxUntil
}

fun Vehicle.with(p: Paper, date: Long?): Vehicle = when (p) {
  Paper.Insurance -> copy(insuranceUntil = date)
  Paper.ThirdParty -> copy(thirdPartyUntil = date)
  Paper.Puc -> copy(pucUntil = date)
  Paper.Service -> copy(serviceOn = date)
  Paper.Rc -> copy(rcUntil = date)
  Paper.Tax -> copy(taxUntil = date)
}

/** The two that are policies, with a company each. */
val POLICIES = listOf(Paper.Insurance, Paper.ThirdParty)

fun Vehicle.insurerOf(p: Paper): String? = if (p == Paper.ThirdParty) thirdPartyInsurer else if (p == Paper.Insurance) insurer else null

private fun midnight(t: Long) = calendarOf(t).let { localTime(it.get(java.util.Calendar.YEAR), it.get(java.util.Calendar.MONTH), it.get(java.util.Calendar.DAY_OF_MONTH)) }

/** Days from today to `date`; negative once it's past. */
fun daysTo(date: Long, now: Long = System.currentTimeMillis()): Int = Math.round((midnight(date) - midnight(now)) / 86_400_000.0).toInt()

/** A paper needs looking at from this many days before. */
const val SOON_DAYS = 30

/** "Expires in 24 days", "Valid till 03 Jan 2027": where a paper stands. A service isn't valid or expired, it's due. */
fun paperLine(p: Paper, date: Long, now: Long = System.currentTimeMillis()): String {
  val n = daysTo(date, now)
  fun days(k: Int) = if (k == 1) "1 day" else "$k days"
  val service = p == Paper.Service
  return when {
    n < 0 -> if (service) "Overdue by ${days(-n)}" else "Expired ${days(-n)} ago"
    n == 0 -> if (service) "Due today" else "Expires today"
    n <= SOON_DAYS -> "${if (service) "Due" else "Expires"} in ${days(n)}"
    else -> "${if (service) "Due" else "Valid till"} ${dateLabel(date)}"
  }
}

/** The same in a word or two, for a tile. */
fun paperWord(date: Long?, now: Long = System.currentTimeMillis()): String = when (val n = date?.let { daysTo(it, now) }) {
  null -> "Add date"
  0 -> "Ends today"
  in 1..SOON_DAYS -> if (n == 1) "1 day left" else "$n days left"
  else -> if (n < 0) "Expired" else "Active"
}

class PaperDue(val vehicle: Vehicle, val paper: Paper, val date: Long)

/** Every dated paper, soonest (or longest expired) first. */
fun papersOf(vehicles: List<Vehicle>): List<PaperDue> =
  vehicles.flatMap { v -> Paper.entries.mapNotNull { p -> v.until(p)?.let { PaperDue(v, p, it) } } }.sortedBy { it.date }

/** The papers that are due soon or already past. */
fun papersDue(vehicles: List<Vehicle>, now: Long = System.currentTimeMillis()) = papersOf(vehicles).filter { daysTo(it.date, now) <= SOON_DAYS }

/** The date to offer on renewal: on from the old one when it's renewed in time, from today when it had lapsed. */
fun nextPaperDate(p: Paper, old: Long?, now: Long = System.currentTimeMillis()): Long = addMonths(maxOf(old ?: 0L, midnight(now)), p.months)

/** "tn 09 ab-1234" → "TN 09 AB 1234", the way a plate reads; anything that isn't one is only tidied. */
fun plate(raw: String): String {
  val s = raw.uppercase().filter { it.isLetterOrDigit() }
  val m = Regex("^([A-Z]{2})(\\d{1,2})([A-Z]{0,3})(\\d{1,4})$").find(s) ?: Regex("^(\\d{2})(BH)(\\d{4})([A-Z]{1,2})$").find(s)
  return m?.groupValues?.drop(1)?.filter { it.isNotEmpty() }?.joinToString(" ") ?: raw.trim().uppercase().replace(Regex("\\s+"), " ")
}

class VehicleCost(val name: String, val color: String, val icon: String?, val total: Double)

private val COSTS = listOf(
  Regex("""\b(?:challan|traffic (?:fine|police)|fine|penalty)\b""", RegexOption.IGNORE_CASE) to VehicleCost("Fines", "#B23A2B", "ms:gavel", 0.0),
  Regex("""\b(?:toll|fastag|parking|netc)\b""", RegexOption.IGNORE_CASE) to VehicleCost("Tolls and parking", "#5E548E", "ms:toll", 0.0),
  Regex("""\b(?:service|servicing|repairs?|garage|tyres?|puncture|mechanic|spares?|car wash)\b""", RegexOption.IGNORE_CASE) to VehicleCost("Service and repairs", "#C98A0B", "ms:build", 0.0),
)

/** Spending by kind, biggest first. Told by the payee and note; when they don't say, it stays under its own category. */
fun costSplit(rows: List<TxnRow>): List<VehicleCost> = rows.groupBy { r ->
  val text = "${r.merchant ?: ""} ${r.note ?: ""}"
  // An insurance payment stays one, whatever its note says ("car service add-on").
  val kind = if (r.categoryName == "Insurance") null else COSTS.find { it.first.containsMatchIn(text) }?.second
  kind?.let { Triple(it.name, it.color, it.icon) } ?: Triple(r.categoryName ?: "Uncategorised", r.categoryColor ?: "#8E8E93", r.categoryIcon)
}.map { (k, l) -> VehicleCost(k.first, k.second, k.third, l.sumOf { it.amount }) }.sortedByDescending { it.total }
