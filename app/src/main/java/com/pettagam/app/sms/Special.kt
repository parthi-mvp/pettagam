package com.pettagam.app.sms

import com.pettagam.app.lib.calendarOf
import com.pettagam.app.lib.localTime
import java.util.Calendar
import kotlin.math.abs

// Alerts that don't say plainly what happened: late ones, second ones, notices of a debit to come, and bills paid for less.

private const val DAY = 86_400_000L
private val PAID_AT = Regex("""(?<![0-9])(20[0-9]{2})-([0-9]{2})-([0-9]{2})[: T]([0-9]{2}):([0-9]{2}):[0-9]{2}(?![0-9])""")

/** The message dated when the payment was made: one that comes days late ("… on 2026-11-14:22:33:41", sent in December) says so itself. */
fun dated(sms: RawSms): RawSms {
  val (y, mo, d, h, mi) = PAID_AT.find(sms.body)?.destructured ?: return sms
  val at = localTime(y.toInt(), mo.toInt() - 1, d.toInt(), h.toInt(), mi.toInt())
  return if (sms.date - at in DAY / 2..90 * DAY) sms.copy(date = at) else sms
}

private val MANDATE_DONE = Regex("""(?:auto-?pay|e-?mandate)\b.{0,20}\bsuccess""", RegexOption.IGNORE_CASE)

/** "AutoPay (E-mandate) Success! …": sent on top of the usual spend alert for the same payment. */
fun isMandateDone(body: String?) = body != null && MANDATE_DONE.containsMatchIn(body)

/** A card bill the bank said it would take from an account on `due` (local midday). It may never send an alert that it did. */
data class AutopayNotice(val card: String, val amount: Double, val account: String, val due: Long)

// shortcut: HDFC's wording only, add other banks' when one turns up that announces a debit and never confirms it.
private val AUTOPAY = Regex(
  """auto-?pay.{0,60}?credit card\s*(?:ending\s*)?[x*]*([0-9]{4})\b.{0,40}?(?:rs\.?|inr|₹)\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)\s*will be (?:deducted|debited) from.{0,20}?a/c\s*(?:no\.?\s*)?[x*]*([0-9]{4}) on ([0-9]{1,2})[/-]([a-z]{3}|[0-9]{1,2})[/-]([0-9]{4}|[0-9]{2})""",
  RegexOption.IGNORE_CASE,
)
private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

fun autopayNotice(body: String?): AutopayNotice? {
  val g = AUTOPAY.find(collapse(body ?: return null))?.groupValues ?: return null
  val month = g[5].toIntOrNull()?.minus(1) ?: MONTHS.indexOf(g[5].lowercase())
  if (month !in 0..11) return null
  return AutopayNotice(g[1], toNumber(g[2]), g[3], localTime(g[6].toInt().let { if (it < 100) 2000 + it else it }, month, g[4].toInt(), 12))
}

/** The day after it was due: until then the debit may still come, or send its own alert. */
internal fun AutopayNotice.isOver(now: Long) = calendarOf(due).let { now >= localTime(it.get(Calendar.YEAR), it.get(Calendar.MONTH), it.get(Calendar.DAY_OF_MONTH) + 1) }

private fun isCred(merchant: String?) = merchant != null && merchantKey(merchant).let { it == "cred" || it.startsWith("cred ") }

/**
 * CRED takes a little less from the bank than it pays to the card, as a discount.
 * shortcut: at most 5% and ₹250 less, raise it if a bigger discount shows up as two entries.
 */
fun isCredDiscount(merchant: String?, debit: Double, bill: Double) = isCred(merchant) && bill - debit > 0.005 && bill - debit <= minOf(bill * 0.05, 250.0)

/** The same card bill: the same amount, or CRED's discounted one. */
internal fun paysBill(merchant: String?, debit: Double, bill: Double) = abs(debit - bill) < 0.005 || isCredDiscount(merchant, debit, bill)
