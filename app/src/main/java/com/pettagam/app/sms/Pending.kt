package com.pettagam.app.sms

import com.pettagam.app.db.Db
import com.pettagam.app.db.getSetting
import kotlinx.coroutines.CancellationException

private const val DAY = 86_400_000L

data class PendingSms(
  /** New transaction alerts not imported yet (duplicates and second card-payment alerts already left out). */
  val count: Int,
  /** Money out and in across them (ATM withdrawals and card bill payments are transfers, so not counted). */
  val out: Double,
  val `in`: Double,
  /** No import has run yet, so this looked at the last 30 days. */
  val firstTime: Boolean,
)

/**
 * What the next SMS import would bring in, for the Home screen: the inbox since the last import, read
 * with the import's own rules but no AI (it runs on every open). Null when SMS can't be read here
 * (no permission yet: the Home then shows the plain import prompt instead).
 */
suspend fun pendingSms(db: Db): PendingSms? {
  if (!isSmsReadingAvailable) return null
  val cursor = getSetting(db, "sms_cursor")?.toLongOrNull() ?: 0
  val inbox = try {
    readInbox(if (cursor > 0) cursor else System.currentTimeMillis() - 30 * DAY, 300)
  } catch (e: CancellationException) {
    throw e
  } catch (e: Exception) {
    return null // no READ_SMS permission yet
  }
  val found = buildCandidates(db, inbox, ai = false)
  var out = 0.0
  var inn = 0.0
  for (c in found) {
    if (c.atm || c.cardPayment || c.paysCardId != null) continue
    if (c.type == "expense") out += c.amount else inn += c.amount
  }
  return PendingSms(found.size, out, inn, cursor == 0L)
}
