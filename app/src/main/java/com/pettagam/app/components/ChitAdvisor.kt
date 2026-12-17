package com.pettagam.app.components

import com.pettagam.app.ui.Sheet
import com.pettagam.app.ui.rememberSheetRef
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pettagam.app.App
import com.pettagam.app.ai.aiChitAdvice
import com.pettagam.app.db.Investment
import com.pettagam.app.db.InvestmentEntry
import com.pettagam.app.db.deleteEntry
import com.pettagam.app.db.recomputeInvested
import com.pettagam.app.db.save
import com.pettagam.app.lib.CashEntry
import com.pettagam.app.lib.ChitAuction
import com.pettagam.app.lib.DISCOUNT_WARN_PCT
import com.pettagam.app.lib.bidCostPct
import com.pettagam.app.lib.chitPlan
import com.pettagam.app.lib.chitSummary
import com.pettagam.app.lib.dateLabel
import com.pettagam.app.lib.haptic
import com.pettagam.app.lib.maxDiscountFor
import com.pettagam.app.lib.money
import com.pettagam.app.lib.monthMath
import com.pettagam.app.lib.parseDate
import com.pettagam.app.lib.parseDetails
import com.pettagam.app.lib.toFixed
import com.pettagam.app.lib.toInputDate
import com.pettagam.app.lib.waitReturnPct
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.Card
import com.pettagam.app.ui.DateField
import com.pettagam.app.ui.Divider
import com.pettagam.app.ui.Field
import com.pettagam.app.ui.Stat
import com.pettagam.app.ui.SwitchRow
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.dialog
import com.pettagam.app.ui.tap
import com.pettagam.app.ui.toast
import kotlinx.coroutines.launch
import kotlin.math.floor
import kotlin.math.roundToLong

/** JS `Number(s.replace(/,/g, ''))`, NaN when blank. */
private fun num(s: String): Double = if (s.isBlank()) Double.NaN else s.replace(",", "").trim().toDoubleOrNull() ?: Double.NaN
private fun pctText(n: Double?) = if (n == null) "–" else "${toFixed(n, 1)}% a year"
/** JS String(n). */
private fun str(n: Double) = java.math.BigDecimal.valueOf(n).stripTrailingZeros().toPlainString()
/** JS Math.round. */
private fun jsRound(n: Double) = floor(n + 0.5).roundToLong()

/** Everything about one chit: where it stands, recording a month's auction, bid-or-wait, and the schedule. */
@Composable
fun ChitPanel(inv: Investment, entries: List<InvestmentEntry>) {
  val details = parseDetails(inv)
  val plan = chitPlan(details)
  val s = if (plan != null) chitSummary(plan, entries.map { CashEntry(it.kind, it.amount, it.date, it.units) }, inv.startDate) else null

  var month by rememberSaveable { mutableStateOf("") }
  var discount by rememberSaveable { mutableStateOf("") }
  var paidAmt by rememberSaveable { mutableStateOf("") }
  var won by rememberSaveable { mutableStateOf(false) }
  var prizeAmt by rememberSaveable { mutableStateOf("") }
  var date by rememberSaveable { mutableStateOf(toInputDate(System.currentTimeMillis())) }
  var bid by rememberSaveable { mutableStateOf("") }
  var target by rememberSaveable { mutableStateOf("12") }
  var showAll by rememberSaveable { mutableStateOf(false) }
  var busy by remember { mutableStateOf(false) }
  val record = rememberSheetRef()

  if (plan == null || s == null) {
    Card {
      Text("Chit calculations", variant = Variant.Heading)
      Text("Add the chit value and number of months (tap Edit) to see dividends, dues and bid advice.", variant = Variant.Muted)
    }
    return
  }

  val mIn = num(month)
  val m = if (mIn.isFinite() && mIn == floor(mIn)) mIn.toInt() else s.next?.m ?: plan.months
  val row = s.schedule[minOf(maxOf(m, 1), plan.months) - 1]
  val d = if (num(discount).isFinite()) num(discount) else row.discount
  val calc = monthMath(plan, d)
  val isPaid = m <= s.paidCount
  val discountWarn =
    if (num(discount).isFinite() && num(discount) > plan.value * DISCOUNT_WARN_PCT / 100) "That’s over ${str(DISCOUNT_WARN_PCT)}% of the chit value, more than most chits allow."
    else if (num(discount).isFinite() && num(discount) > 0 && num(discount) < plan.commission) "Below the ${money(plan.commission)} foreman commission, so there’s no dividend."
    else null

  fun pickMonth(v: String) {
    month = v
    won = details.wonMonth != null && (num(v).takeIf { it.isFinite() }?.toInt() ?: s.next?.m ?: plan.months) == details.wonMonth
  }

  fun saveMonth() {
    if (m < 1 || m > plan.months) return dialog("Month must be between 1 and ${plan.months}")
    val whenMs = parseDate(date)
    if (!isPaid && whenMs == null) return dialog("Date must be DD/MM/YYYY")
    val amount = if (num(paidAmt).isFinite()) num(paidAmt) else jsRound(calc.net).toDouble()
    val prize = if (num(prizeAmt).isFinite()) num(prizeAmt) else calc.prize
    if (!isPaid && !(amount > 0)) return dialog("Enter the amount you paid")
    if (won && !(prize > 0)) return dialog("Enter the prize you received")
    busy = true
    App.scope.launch {
      try {
        val db = App.db
        val auctions = (details.auctions ?: emptyList()).filter { it.m != m }.toMutableList()
        if (num(discount).isFinite()) auctions += ChitAuction(m, num(discount))
        val next = parseDetails(inv).apply {
          this.auctions = auctions.sortedBy { it.m }
          wonMonth = if (won) m else details.wonMonth.takeIf { it != m }
        }
        save(db, inv.copy(details = next.toString()))
        // "Won" turned off: the prize recorded with it goes too.
        if (!won && details.wonMonth == m) entries.filter { it.kind == "payout" }.forEach { deleteEntry(db, it) }
        if (!isPaid) {
          save(db, InvestmentEntry(investmentId = inv.id, kind = "contribution", date = whenMs!!, amount = amount, units = 1.0, note = "Month $m"))
          if (won && !s.prized) save(db, InvestmentEntry(investmentId = inv.id, kind = "payout", date = whenMs, amount = prize, units = null, note = "Prize, month $m"))
        }
        recomputeInvested(db, inv.id)
        haptic.success()
        toast.success(if (isPaid) "Month $m auction updated" else "Month $m saved")
        month = ""
        discount = ""
        paidAmt = ""
        prizeAmt = ""
        won = false
        record.dismiss()
      } catch (e: Exception) {
        toast.error("Couldn’t save it: ${e.message ?: e}")
        busy = false // only here: by now the next month is filled in, and a second tap would save that
      }
    }
  }

  // Bid advice is for the next unpaid month, and only while you haven't won yet.
  val bm = s.next?.m ?: 0
  val canBid = !s.prized && !s.done && bm >= 1 && bm < plan.months
  val bidD = num(bid)
  val cost = if (canBid && bidD.isFinite()) bidCostPct(plan, bm, bidD) else null
  val maxD = if (canBid && num(target).isFinite()) maxDiscountFor(plan, bm, num(target)) else null
  val wait = if (canBid) waitReturnPct(plan, bm) else null
  val shown = if (showAll) s.schedule else s.schedule.subList(maxOf(0, s.paidCount - 2), minOf(s.schedule.size, s.paidCount + 4))

  Card(gap = 12.dp) {
    Text("Chit status", variant = Variant.Heading)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      Stat("Paid · ${s.paidCount}/${plan.months}", money(s.paid), Modifier.weight(1f))
      Stat("Dividends so far", money(s.dividendsSoFar), Modifier.weight(1f), color = if (s.dividendsSoFar > 0) theme.success else null)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      if (s.prized) Stat(if (s.pendingPrize != 0.0) "Prize (to receive)" else "Prize received", money(if (s.received != 0.0) s.received else s.pendingPrize), Modifier.weight(1f))
      else Stat("Payout at end (est.)", money(s.finalPayout), Modifier.weight(1f))
      Stat(
        "Still to pay (est.) · ${plan.months - s.paidCount} left", money(s.remainingDues), Modifier.weight(1f),
        color = if (s.remainingDues > 0) theme.danger else null,
      )
    }
    val rate = s.rate
    Stat(
      if (s.done) "Final result" else "Projected result for the whole chit",
      "${if (s.result >= 0) "+" else "−"}${money(kotlin.math.abs(s.result))}${if (rate != null) " · ${if (rate.kind == "return") "earns" else "costs"} ${toFixed(rate.pct, 1)}%/yr" else ""}",
      color = if (s.result >= 0) theme.success else theme.danger,
    )
    val nx = s.next
    if (nx != null && s.nextDueDate != null) {
      Text(
        "Next: month ${nx.m}, about ${money(jsRound(nx.net).toDouble())} on ${dateLabel(s.nextDueDate)}${if (nx.recorded) "" else " (estimate until the auction is recorded)"}.",
        variant = Variant.Small,
      )
    }
    Button("Record a month", { pickMonth(""); busy = false; record.present() }, fullWidth = true, icon = "plus")
    Text(
      "${money(plan.sub)} subscription − dividend + ${money(jsRound(plan.gstPerMember).toDouble())} GST share. Commission ${money(plan.commission)} a month. Future months assume the average of your last 3 recorded discounts.",
      variant = Variant.Small,
    )
  }

  Sheet(record, "Record a month", scrollable = true, full = true, footer = { Button(if (isPaid) "Update month $m" else "Save month $m", { saveMonth() }, loading = busy, fullWidth = true) }) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      Field("Month", month, ::pickMonth, Modifier.width(90.dp), keyboard = KeyboardType.Number, placeholder = (s.next?.m ?: plan.months).toString())
      Field(
        "Auction discount (₹)", discount, { discount = it }, Modifier.weight(1f), keyboard = KeyboardType.Decimal,
        placeholder = if (row.recorded) str(row.discount) else "From the monthly statement", error = discountWarn,
      )
    }
    Text("Month $m: dividend ${money(calc.dividend, true)} · you pay ${money(calc.net, true)} · winner gets ${money(calc.prize)}", variant = Variant.Small)
    if (isPaid) {
      Text("Month $m is already paid. Saving updates only its auction discount${if (details.wonMonth == m) " and whether you won" else ""}.", variant = Variant.Small)
      if (details.wonMonth == m) SwitchRow("I won this month’s auction", won, { won = it }, description = "Turn off if this was a mistake: the prize is removed too")
    } else {
      Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Field("Amount paid (₹)", paidAmt, { paidAmt = it }, Modifier.weight(1f), keyboard = KeyboardType.Decimal, placeholder = jsRound(calc.net).toString())
        DateField("Paid on", date, { date = it }, Modifier.weight(1f))
      }
      if (!s.prized) SwitchRow("I won this month’s auction", won, { won = it }, description = "Records the prize and switches to what you still owe")
      if (won && !s.prized) {
        Field(
          "Prize received (₹)", prizeAmt, { prizeAmt = it }, keyboard = KeyboardType.Decimal, placeholder = jsRound(calc.prize).toString(),
          hint = "Use the amount actually credited, after any document or surety charges.",
        )
      }
    }
  }

  if (canBid) {
    Card(gap = 12.dp) {
      Text("Bid in month $bm or wait?", variant = Variant.Heading)
      Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Field("Discount you’d bid (₹)", bid, { bid = it }, Modifier.weight(1f), keyboard = KeyboardType.Decimal, placeholder = "e.g. 20000")
        Field("Max cost %", target, { target = it }, Modifier.width(110.dp), keyboard = KeyboardType.Decimal, placeholder = "12")
      }
      if (bidD.isFinite()) {
        Text("Prize ${money(plan.value - bidD)}. Taking it now costs about ${pctText(cost)} on the ${plan.months - bm} installments after it.")
      }
      val t = num(target)
      Text(
        if (maxD == null) "Even the lowest bid costs more than ${if (t.isNaN() || t == 0.0) "0" else str(t)}% a year this month."
        else "To keep the cost under ${str(t)}% a year, bid at most ${money(maxD)} (prize ${money(plan.value - maxD)}).",
      )
      Text("Waiting to the end earns about ${pctText(wait)} on what you still pay.")
      Text("Compare: personal loan ~11–16%, gold loan ~9–12%, FD ~6.5–7.5% a year.", variant = Variant.Small)
    }
  }
  if (canBid && bidD.isFinite()) {
    key("$bid|$target") {
      AiNote("Should I bid? Ask AI") {
        aiChitAdvice(
          inv, month = bm, months = plan.months, discount = bidD, prizeNow = plan.value - bidD, costPct = cost, targetPct = num(target),
          maxDiscount = maxD, waitReturnPct = wait, finalPayout = s.finalPayout, remainingDues = s.remainingDues,
        )
      }
    }
  }

  Card(gap = 0.dp) {
    Text("Schedule", variant = Variant.Heading)
    shown.forEachIndexed { i, x ->
      if (i > 0) Divider()
      Row(
        Modifier.fillMaxWidth().tap("Record month ${x.m}") { month = x.m.toString(); record.present() }.padding(vertical = 8.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
      ) {
        Text(x.m.toString(), Modifier.width(34.dp), weight = 500)
        Column(Modifier.weight(1f)) {
          Text(
            "Discount ${money(x.discount)}${if (x.recorded) "" else " (est.)"} · dividend ${money(x.dividend)}${if (plan.wonMonth == x.m) " · you won" else ""}",
            variant = Variant.Small,
          )
        }
        Text("${if (x.m <= s.paidCount) "✓ " else ""}${money(jsRound(x.net).toDouble())}", tone = if (x.m <= s.paidCount) Tone.Success else Tone.Default)
      }
    }
    Button(
      if (showAll) "Show fewer months" else "Show all ${plan.months} months", { showAll = !showAll },
      size = ButtonSize.Sm, variant = ButtonVariant.Link, fullWidth = true,
    )
  }
}
