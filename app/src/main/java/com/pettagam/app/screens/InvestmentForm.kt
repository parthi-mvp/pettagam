package com.pettagam.app.screens

import com.pettagam.app.lib.nextDue
import com.pettagam.app.lib.puritiesOf
import com.pettagam.app.lib.usualIncome
import com.pettagam.app.lib.paysIncome
import com.pettagam.app.lib.incomePrincipal
import com.pettagam.app.lib.incomePlan
import com.pettagam.app.lib.incomeOf
import com.pettagam.app.lib.officialRate
import com.pettagam.app.lib.rateBook
import com.pettagam.app.lib.RateBook
import com.pettagam.app.components.TypeRow
import com.pettagam.app.components.TypePage
import com.pettagam.app.components.TypeChoices
import com.pettagam.app.theme.hex
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import com.pettagam.app.components.INVESTMENT_TYPE_COLOR
import com.pettagam.app.ui.pressable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import com.pettagam.app.components.Icon
import com.pettagam.app.components.TickGauge
import com.pettagam.app.lib.CashFlow
import com.pettagam.app.lib.Flow
import com.pettagam.app.lib.compoundingFor
import com.pettagam.app.lib.dateLabel
import com.pettagam.app.lib.dueDates
import com.pettagam.app.lib.maturityValue
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.BigAmount
import com.pettagam.app.ui.DateRow
import com.pettagam.app.ui.FormPanel
import com.pettagam.app.ui.FormRow
import com.pettagam.app.ui.GroupLabel
import com.pettagam.app.ui.IconTile
import com.pettagam.app.ui.OptionRow
import com.pettagam.app.ui.Panel
import com.pettagam.app.ui.Reading
import com.pettagam.app.ui.RowDivider
import com.pettagam.app.ui.SearchBox
import com.pettagam.app.ui.Sheet
import com.pettagam.app.ui.rememberSheetRef
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pettagam.app.App
import com.pettagam.app.components.AccountPicker
import com.pettagam.app.components.INVESTMENT_TYPE_OPTIONS
import com.pettagam.app.components.PriceLinkField
import com.pettagam.app.components.canLinkPrice
import com.pettagam.app.db.EntryInput
import com.pettagam.app.db.INVESTMENT_TYPE_LABELS
import com.pettagam.app.db.Investment
import com.pettagam.app.db.getInvestment
import com.pettagam.app.db.listAccounts
import com.pettagam.app.db.recomputeInvested
import com.pettagam.app.db.save
import com.pettagam.app.db.saveEntry
import com.pettagam.app.db.useLiveQuery
import com.pettagam.app.invest.refreshPrices
import com.pettagam.app.lib.CHIT_DEFAULTS
import com.pettagam.app.lib.Details
import com.pettagam.app.lib.EVERY_LABEL
import com.pettagam.app.lib.MAX_COMMISSION_PCT
import com.pettagam.app.lib.PAYOUTS
import com.pettagam.app.lib.Schedule
import com.pettagam.app.lib.chitAddMonths
import com.pettagam.app.lib.defaultInflowKind
import com.pettagam.app.lib.fdAccruedValue
import com.pettagam.app.lib.haptic
import com.pettagam.app.lib.hasPayoutMode
import com.pettagam.app.lib.hasPurity
import com.pettagam.app.lib.detailLabels
import com.pettagam.app.lib.infoJson
import com.pettagam.app.lib.infoOf
import com.pettagam.app.ai.paymentsOf
import com.pettagam.app.ai.saveOpening
import org.json.JSONArray
import com.pettagam.app.lib.isFdLike
import com.pettagam.app.lib.money
import com.pettagam.app.lib.parseDate
import com.pettagam.app.lib.parseDetails
import com.pettagam.app.lib.scheduleOf
import com.pettagam.app.lib.taxSaverOf
import com.pettagam.app.lib.toInputDate
import com.pettagam.app.lib.usesGrams
import com.pettagam.app.lib.usesMaturity
import com.pettagam.app.lib.usesRate
import com.pettagam.app.lib.usesUnits
import com.pettagam.app.nav.Params
import com.pettagam.app.nav.StackOptions
import com.pettagam.app.nav.router
import com.pettagam.app.theme.Duration
import com.pettagam.app.theme.EASE_OUT
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.ui.Chips
import com.pettagam.app.ui.Choice
import com.pettagam.app.ui.Field
import com.pettagam.app.ui.FormSection
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.SwitchRow
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.toast
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.roundToLong

// Sections that come and go with the type fade in and leave faster.
private val ENTER = fadeIn(tween(Duration.ENTER, easing = EASE_OUT))
private val EXIT = fadeOut(tween(140))

/** `Number(s.replace(/,/g, ''))`, null when blank. Junk is null too (JS gives NaN, which would store as NULL). */
private fun num(s: String): Double? = if (s.isBlank()) null else s.replace(",", "").trim().toDoubleOrNull()?.takeIf { it.isFinite() }
private fun Double?.truthy() = this != null && this != 0.0
/** JS String(n). */
private fun str(n: Double) = java.math.BigDecimal.valueOf(n).stripTrailingZeros().toPlainString()
private fun jsRound(n: Double) = floor(n + 0.5).roundToLong()
private fun hasLink(l: Details) = (l.mfScheme ?: 0) != 0 || !l.coinId.isNullOrEmpty() || !l.npsScheme.isNullOrEmpty()

private fun sameLink(inv: Investment?, l: Details): Boolean {
  val o = if (inv != null) parseDetails(inv) else Details()
  return inv != null && o.mfScheme == l.mfScheme && o.coinId == l.coinId && o.npsScheme == l.npsScheme
}

@Composable
fun InvestmentFormScreen(p: Params) {
  val id = p["id"]
  var existing by remember { mutableStateOf<Investment?>(null) }
  // Besides `id` (edit), the assistant can open this filled in; nothing is added until Save.
  var type by rememberSaveable { mutableStateOf(p["type"]?.takeIf { it in INVESTMENT_TYPE_LABELS } ?: "fd") }
  var name by rememberSaveable { mutableStateOf(p["name"]?.ifEmpty { null } ?: "") }
  var institution by rememberSaveable { mutableStateOf(p["institution"]?.ifEmpty { null } ?: "") }
  var invested by rememberSaveable { mutableStateOf(p["invested"]?.ifEmpty { null } ?: "") }
  var current by rememberSaveable { mutableStateOf("") }
  var quantity by rememberSaveable { mutableStateOf(p["quantity"]?.ifEmpty { null } ?: "") }
  var rate by rememberSaveable { mutableStateOf(p["rate"]?.ifEmpty { null } ?: "") }
  val now = rememberSaveable { System.currentTimeMillis() }
  var start by rememberSaveable { mutableStateOf(p["start"]?.ifEmpty { null } ?: toInputDate(now)) }
  var maturity by rememberSaveable { mutableStateOf(p["maturity"]?.ifEmpty { null } ?: "") }
  var chitValue by rememberSaveable { mutableStateOf("") }
  var months by rememberSaveable { mutableStateOf("") }
  var installment by rememberSaveable { mutableStateOf("") }
  var members by rememberSaveable { mutableStateOf("") }
  var commissionPct by rememberSaveable { mutableStateOf(str(CHIT_DEFAULTS.commissionPct)) }
  var gstPct by rememberSaveable { mutableStateOf(str(CHIT_DEFAULTS.gstPct)) }
  var paidCount by rememberSaveable { mutableStateOf("") }
  var notes by rememberSaveable { mutableStateOf(p["notes"]?.ifEmpty { null } ?: "") }
  var linkJson by rememberSaveable { mutableStateOf("{}") }
  var linkName by rememberSaveable { mutableStateOf<String?>(null) }
  var payout by rememberSaveable { mutableStateOf(p["payout"]?.ifEmpty { null } ?: "cumulative") }
  var planAmount by rememberSaveable { mutableStateOf(p["planAmount"]?.ifEmpty { null } ?: "") }
  var planEvery by rememberSaveable { mutableStateOf(p["planEvery"]?.ifEmpty { null } ?: "1") }
  var planNext by rememberSaveable { mutableStateOf(p["planNext"]?.ifEmpty { null } ?: "") }
  var incomeAmount by rememberSaveable { mutableStateOf(p["incomeAmount"] ?: "") }
  var incomeEvery by rememberSaveable { mutableStateOf(p["incomeEvery"] ?: "") }
  var incomeNext by rememberSaveable { mutableStateOf(p["incomeNext"] ?: "") }
  var rateFrom by rememberSaveable { mutableStateOf("") }
  var planLast by rememberSaveable { mutableStateOf(p["planLast"] ?: "") }
  var maturityAmount by rememberSaveable { mutableStateOf(p["maturityAmount"] ?: "") }
  var infoText by rememberSaveable { mutableStateOf(p["info"]?.ifEmpty { null } ?: "[]") }
  val info = remember(infoText) { infoOf(JSONArray(infoText)) }
  // From a document (the assistant): they're saved one by one, as long as the total isn't typed over.
  val payments = remember { runCatching { paymentsOf(JSONArray(p["payments"])) }.getOrDefault(emptyList()) }
  val payouts = remember { runCatching { paymentsOf(JSONArray(p["payouts"])) }.getOrDefault(emptyList()) }
  var purity by rememberSaveable { mutableStateOf(p["purity"]?.ifEmpty { null }) }
  var taxSaver by rememberSaveable { mutableStateOf(p["taxSaver"] == "1") }
  var paidFrom by rememberSaveable { mutableStateOf(!p["accountId"].isNullOrEmpty()) }
  var accountId by rememberSaveable { mutableStateOf(p["accountId"]?.ifEmpty { null }) }
  var loaded by rememberSaveable { mutableStateOf(false) }
  // One save per visit: a double tap must not add the row twice or go back two screens.
  var saving by remember { mutableStateOf(false) }
  val accounts = useLiveQuery(listOf("accounts")) { d -> listAccounts(d) }.data
  val link = remember(linkJson) { parseDetails(linkJson) }

  LaunchedEffect(id) {
    if (id == null) return@LaunchedEffect
    App.dbReady.await()
    val i = getInvestment(App.db, id) ?: return@LaunchedEffect
    existing = i
    if (loaded) return@LaunchedEffect // fields already hold the user's edits (screen recreated)
    type = i.type
    name = i.name
    institution = i.institution ?: ""
    invested = str(i.investedAmount)
    current = str(i.currentValue)
    quantity = i.quantity?.let(::str) ?: ""
    rate = i.interestRate?.let(::str) ?: ""
    start = toInputDate(i.startDate)
    maturity = toInputDate(i.maturityDate)
    val d = parseDetails(i)
    chitValue = d.chitValue.takeIf { it.truthy() }?.let(::str) ?: ""
    months = d.months?.takeIf { it != 0 }?.toString() ?: ""
    installment = d.installment.takeIf { it.truthy() }?.let(::str) ?: ""
    members = d.members?.takeIf { it != 0 }?.toString() ?: ""
    commissionPct = str(d.commissionPct ?: CHIT_DEFAULTS.commissionPct)
    gstPct = str(d.gstPct ?: CHIT_DEFAULTS.gstPct)
    notes = i.notes ?: ""
    linkJson = d.toString()
    val sch = d.schedule
    payout = d.payout ?: "cumulative"
    planAmount = if (sch != null) str(sch.amount) else ""
    planEvery = (sch?.every ?: 1).toString()
    planNext = if (sch != null) toInputDate(sch.next) else ""
    planLast = toInputDate(sch?.last)
    rateFrom = toInputDate(d.rateFrom)
    d.income?.let { inc ->
      // Left blank when it's just the usual amount, so it follows a changed rate.
      val usual = usualIncome(i.type, incomePrincipal(i.investedAmount, i.quantity, d.info), i.interestRate, inc.every)
      incomeAmount = if (usual != null && abs(usual - inc.amount) < 1) "" else str(inc.amount)
      incomeEvery = inc.every.toString()
      incomeNext = toInputDate(inc.next)
    }
    maturityAmount = d.maturityAmount?.let(::str) ?: ""
    infoText = infoJson(d.info).toString()
    purity = d.purity
    taxSaver = d.taxSaver == true
    loaded = true
  }

  val ex = existing
  val startMs = parseDate(start)
  val maturityMs = if (maturity.isNotEmpty()) parseDate(maturity) else null
  val fdSuggestion =
    if (isFdLike(type) && num(invested).truthy() && num(rate).truthy() && startMs != null && startMs != 0L) fdAccruedValue(num(invested)!!, num(rate)!!, startMs, now, maturityMs) else null

  // Name is optional: "SBI Fixed Deposit" is a fine default.
  val defaultName = listOfNotNull(institution.trim().ifEmpty { null }, INVESTMENT_TYPE_LABELS[type]).joinToString(" ")

  // Subscription = chit value ÷ members when not given.
  val per = num(members) ?: num(months)
  val defaultInstallment = if (num(chitValue).truthy() && per.truthy()) jsRound(num(chitValue)!! / per!!) else null

  val plan = scheduleOf(type)
  val saver = taxSaverOf(type)

  // What it pays out regularly: as typed, and the rest worked out from the rate and the start date.
  val incomeKind = incomeOf(type)?.takeIf { paysIncome(type, payout) }
  val income = if (incomeKind == null) null else incomePlan(
    type, payout, incomePrincipal(ex?.investedAmount ?: num(invested) ?: 0.0, ex?.quantity ?: num(quantity), info), num(rate)?.takeIf { it.isFinite() }, startMs, maturityMs, now,
    num(incomeAmount)?.takeIf { it.isFinite() }, incomeEvery.toIntOrNull()?.takeIf { it in incomeKind.every }, parseDate(incomeNext),
  )

  fun onSave() {
    if (saving) return
    val planNextMs = if (planNext.isNotEmpty()) parseDate(planNext) else null
    val pa = num(planAmount)
    if (plan != null && pa != null && !(pa > 0 && planNextMs != null && planNextMs != 0L)) return toast.error("Enter the ${plan.label.lowercase()} amount and its next date")
    val planLastMs = parseDate(planLast)
    if (plan != null && pa != null && planLastMs != null && planLastMs < planNextMs!!) return toast.error("The last ${plan.label.lowercase()} can’t be before the next one")
    val pays = num(maturityAmount)
    if (pays != null && !(pays > 0 && pays < 1e12)) return toast.error("Enter the maturity amount as a plain number")
    if (ex == null && paidFrom && accountId == null) return toast.error("Pick the account you paid from")
    val inv = num(invested) ?: 0.0
    val cur = num(current) ?: fdSuggestion ?: inv
    if (type == "chit") {
      val c = num(commissionPct) ?: CHIT_DEFAULTS.commissionPct
      if (c < 0 || c > MAX_COMMISSION_PCT) return toast.error("Foreman commission can be at most ${str(MAX_COMMISSION_PCT)}% by law")
      if ((num(months) ?: 0.0) < 2) return toast.error("Enter the number of months")
      if ((num(paidCount) ?: 0.0) > (num(months) ?: 0.0)) return toast.error("Installments paid can’t exceed the months")
    }
    val details = (if (ex != null) parseDetails(ex) else Details()).apply {
      if (type == "chit") {
        // Keep recorded auctions and the won month when editing.
        this.chitValue = num(chitValue)
        this.months = num(months)?.roundToInt()
        this.installment = num(installment) ?: defaultInstallment?.toDouble()
        this.members = num(members)?.roundToInt()
        this.commissionPct = num(commissionPct) ?: CHIT_DEFAULTS.commissionPct
        this.gstPct = num(gstPct) ?: CHIT_DEFAULTS.gstPct
      } else {
        // What's stored stays (a fund's last price), unless the fund or coin changed, or the type no longer has one.
        if (canLinkPrice(type) && hasLink(link)) {
          for (k in link.json.keys()) json.put(k, link.json.get(k))
          if (!sameLink(ex, link)) {
            livePrice = null
            livePriceAt = null
          }
        } else {
          mfScheme = null
          coinId = null
          npsScheme = null
          if (!json.has("kite")) { // a Kite holding's price comes with its units, not from a link
            livePrice = null
            livePriceAt = null
          }
        }
        this.payout = if (hasPayoutMode(type)) payout else null
        schedule = if (plan != null && pa.truthy() && planNextMs != null && planNextMs != 0L) Schedule(pa!!, planEvery.toInt(), planNextMs, planLastMs) else null
        this.income = income
        this.rateFrom = if (officialRate(type) != null && num(rate) != null && num(rate) != officialRate(type)) parseDate(rateFrom) else null
        this.maturityAmount = if (usesMaturity(type)) pays else null
        this.info = info
        this.purity = purity.takeIf { it in puritiesOf(type) && hasPurity(type) }
        this.taxSaver = if (saver != null) taxSaver else null
      }
    }
    // A chit ends with its last installment: start + (months − 1).
    val chitEnd = if (type == "chit" && startMs != null && startMs != 0L && num(months).truthy()) chitAddMonths(startMs, num(months)!!.toInt() - 1) else null
    val label = name.trim().ifEmpty { defaultName }
    saving = true
    App.scope.launch {
      val db = App.db
      val newId = save(
        db,
        Investment(
          id = ex?.id ?: "",
          type = type,
          name = label,
          institution = institution.trim().ifEmpty { null },
          investedAmount = ex?.investedAmount ?: inv,
          // Worked out from the entries (db/Investments.kt); this is only the starting point.
          currentValue = ex?.currentValue ?: if (type == "chit") inv else jsRound(cur * 100) / 100.0,
          quantity = if (ex != null) ex.quantity else num(quantity),
          interestRate = num(rate),
          startDate = startMs,
          maturityDate = chitEnd ?: maturityMs,
          details = details.toString(),
          notes = notes.trim().ifEmpty { null },
        ),
      )
      // New holding: record the initial amount as the first entry so history is complete, and (if
      // asked) in the account it was paid from. A different value today becomes a value update.
      val created = if (ex != null) null else getInvestment(db, newId)
      if (created != null && inv > 0) {
        if (payments.isNotEmpty() && abs(payments.sumOf { it.amount } - inv) < 0.01) saveOpening(db, created, payments, payments[0].copy(units = num(quantity)), if (paidFrom) accountId else null, payouts)
        else saveEntry(
          db, created,
          EntryInput(
            kind = defaultInflowKind(type),
            date = startMs ?: now,
            amount = inv,
            // For chits, units = how many installments the opening amount covers.
            units = if (type == "chit") num(paidCount) ?: 1.0 else num(quantity),
            note = if (type == "chit" && num(paidCount).truthy()) "Opening: ${str(num(paidCount)!!)} installments" else "Opening amount",
            accountId = if (paidFrom) accountId else null,
          ),
        )
        val today = num(current)
        if (type != "chit" && !isFdLike(type) && today != null && abs(today - inv) >= 1) {
          saveEntry(db, created, EntryInput(kind = "valuation", date = now, amount = today, units = if (usesUnits(type)) num(quantity) else null, note = null, accountId = null))
        }
      } else if (ex != null) recomputeInvested(db, newId)
      if (hasLink(link)) App.scope.launch { runCatching { refreshPrices(db, true) } }
      haptic.success()
      toast.success(if (ex != null) "Changes saved" else "$label added")
      router.back()
    }
  }

  // Close the keyboard and the button is there; while typing, the form has the whole screen.
  Screen(footer = { Button(if (ex != null) "Save changes" else "Add investment", { onSave() }, size = ButtonSize.Lg, fullWidth = true, icon = if (ex != null) "check" else "plus") }) {
    StackOptions(title = if (ex != null) "Edit investment" else "New investment")
    TypeRow(CHOICES, type) { type = it }

    Column(Modifier.fillMaxWidth().padding(top = 10.dp), Arrangement.spacedBy(2.dp)) {
      Text(if (type == "chit") "Paid so far" else if (ex != null) "Put in" else "Amount", variant = Variant.Eyebrow)
      BigAmount(invested, { invested = it }, "Amount invested in rupees", enabled = ex == null)
      if (ex != null) Text("Updated from the entries on the investment screen", variant = Variant.Small)
      else if (payments.size > 1) Text(if (abs(payments.sumOf { it.amount } - (num(invested) ?: 0.0)) < 0.01) "Saved as ${payments.size} payments, each on its own date" + (if (payouts.isEmpty()) "" else ", and ${payouts.size} payout${if (payouts.size == 1) "" else "s"}") else "Saved as one payment, because the amount was changed", variant = Variant.Small)
    }

    Preview(
      type, num(invested) ?: 0.0, num(rate), num(quantity), startMs?.takeIf { it != 0L } ?: now, maturityMs?.takeIf { it != 0L }, payout,
      schedule = num(planAmount)?.takeIf { it > 0 }?.let { a -> parseDate(planNext)?.let { Schedule(a, planEvery.toIntOrNull() ?: 1, it, parseDate(planLast)) } },
      today = fdSuggestion?.toDouble(), months = num(months)?.toInt(), book = rateBook(type, num(rate), parseDate(rateFrom)), installment = num(installment) ?: defaultInstallment?.toDouble(), now = now,
    )

    if (ex == null && type != "chit") FormPanel(note = if (paidFrom) "Recorded in that account too, so its balance is right. Not counted as spending." else null) {
      Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp)) {
        SwitchRow("Paid from one of my accounts", paidFrom, { paidFrom = it })
        AnimatedVisibility(paidFrom, enter = ENTER, exit = EXIT) { AccountPicker("Account", accounts ?: emptyList(), accountId, { accountId = it }) }
      }
    }

    if (canLinkPrice(type)) FormPanel(if (type == "mutual_fund") "Live NAV" else "Live price") {
      Box(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        PriceLinkField(
          type = type,
          value = link,
          label = linkName ?: if (hasLink(link)) name.ifEmpty { null } else null,
          onChange = { pk ->
            linkJson = pk?.link?.toString() ?: "{}"
            linkName = pk?.name
            if (pk != null && name.isBlank()) name = pk.name
          },
        )
      }
    }

    FormPanel("Details") {
      FormRow(
        if (type == "chit") "Chit company" else if (type == "stock" || type == "mutual_fund") "Broker / AMC" else "Bank / institution",
        institution, { institution = it },
        placeholder = if (type == "chit") "Shriram…" else if (type == "stock" || type == "mutual_fund") "Zerodha…" else "SBI, HDFC…",
      )
      RowDivider()
      FormRow("Name", name, { name = it }, placeholder = defaultName)
    }

    if (type == "chit") FormPanel(
      "Chit details",
      if (ex == null) "Already running? Enter how many months the “Paid so far” amount covers, and set Start to the first installment’s date. Record each month’s auction on the chit’s screen."
      else "Record each month’s auction and payment on the chit’s screen.",
    ) {
      FormRow("Chit value", chitValue, { chitValue = it }, money = true, placeholder = "0")
      RowDivider()
      FormRow("Months", months, { months = it }, number = true, placeholder = "20")
      RowDivider()
      FormRow("Installment", installment, { installment = it }, money = true, placeholder = defaultInstallment?.toString() ?: "0", hint = "Full amount before dividend")
      RowDivider()
      FormRow("Members", members, { members = it }, number = true, placeholder = months.ifEmpty { "Same as months" })
      RowDivider()
      FormRow("Commission", commissionPct, { commissionPct = it }, number = true, suffix = "%", placeholder = "0", hint = "Max ${str(MAX_COMMISSION_PCT)}%")
      RowDivider()
      FormRow("GST on commission", gstPct, { gstPct = it }, number = true, suffix = "%", placeholder = "0")
      if (ex == null) {
        RowDivider()
        FormRow("Installments already paid", paidCount, { paidCount = it }, number = true, placeholder = "0")
      }
    }

    // What makes it grow: units, a rate, or a value you type.
    val typesValue = ex == null && !isFdLike(type)
    if (usesUnits(type) || usesRate(type) || typesValue) FormPanel(
      "Growth",
      if (ex != null) "The value is worked out from the entries, prices and interest rate. Update it on the investment’s screen."
      else if (isFdLike(type)) "Its value grows on its own at the interest rate."
      else if (canLinkPrice(type) && hasLink(link)) "Leave the value blank: the live price sets it." else "Leave the value blank if it hasn’t changed.",
    ) {
      if (usesUnits(type)) FormRow(
        if (usesGrams(type)) "Weight" else "Units / shares", quantity, { quantity = it }, number = true, suffix = if (usesGrams(type)) "g" else null, placeholder = "0", enabled = ex == null,
      )
      if (usesUnits(type) && (usesRate(type) || typesValue)) RowDivider()
      val officialNow = officialRate(type)
      if (usesRate(type)) FormRow("Interest a year", rate, { rate = it }, number = true, suffix = "%", placeholder = officialNow?.let(::str) ?: "7.1", hint = if (officialNow != null) "The official rate of every past year is built in. Type one only if yours differs." else null)
      if (officialNow != null && num(rate) != null && num(rate) != officialNow) {
        RowDivider()
        DateRow("This rate since", rateFrom, { rateFrom = it }, hint = "Leave empty if it was always this")
      }
      if (usesRate(type) && typesValue) RowDivider()
      if (typesValue) FormRow("Value today", current, { current = it }, money = true, placeholder = "Same as invested")
    }

    if (hasPayoutMode(type)) FormSection("Interest paid") {
      Chips(PAYOUTS, payout, { payout = it })
      Text(
        if (payout == "cumulative") "Interest is added to the deposit and compounds until maturity."
        else "Interest goes to your bank; the deposit stays at what you put in.",
        variant = Variant.Caption,
      )
    }

    if (incomeKind != null) FormPanel(
      "${incomeKind.label} it pays you",
      if (income != null) "${money(income.amount, income.amount % 1 != 0.0)} ${EVERY_LABEL[income.every]?.lowercase()}, next on ${dateLabel(nextDue(income, now) ?: income.next)}. You’ll get a reminder, and can add each one with a tap when it comes."
      else if (usesRate(type)) "Enter the amount and interest rate to work it out, or type what you get." else "Enter what you get and when, for reminders.",
    ) {
      val usual = usualIncome(type, incomePrincipal(ex?.investedAmount ?: num(invested) ?: 0.0, ex?.quantity ?: num(quantity), info), num(rate), income?.every ?: incomeEvery.toIntOrNull() ?: incomeKind.every[0])
      FormRow("Amount each time", incomeAmount, { incomeAmount = it }, money = true, placeholder = usual?.let(::str) ?: "Optional")
      RowDivider()
      DateRow("Next one", incomeNext, { incomeNext = it }, hint = if (incomeNext.isEmpty() && income != null) dateLabel(income.next) else null)
      if (incomeKind.every.size > 1 && !hasPayoutMode(type)) Chips(incomeKind.every.sorted().map { Choice(it.toString(), EVERY_LABEL[it] ?: "") }, incomeEvery.ifEmpty { incomeKind.every[0].toString() }, { incomeEvery = it }, Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
    }

    if (plan != null) FormPanel(
      plan.label, "Used for reminders${if (type == "rd") " and the maturity estimate" else ""}. Record each payment as an entry when it’s made.",
    ) {
      FormRow("Amount", planAmount, { planAmount = it }, money = true)
      RowDivider()
      DateRow("Next due", planNext, { planNext = it })
      RowDivider()
      DateRow("Last due (if it ends)", planLast, { planLast = it })
      if (plan.every.size > 1) Chips(plan.every.map { Choice(it.toString(), EVERY_LABEL[it] ?: "") }, planEvery, { planEvery = it }, Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
    }

    if (hasPurity(type)) FormSection("Purity") { Chips(puritiesOf(type).map { Choice(it, it) }, purity, { purity = it }) }

    FormPanel("Dates") {
      DateRow("Start", start, { start = it })
      if (usesMaturity(type) && type != "chit") {
        RowDivider()
        DateRow("Matures on", maturity, { maturity = it })
        RowDivider()
        FormRow("Pays at maturity", maturityAmount, { maturityAmount = it }, money = true, placeholder = "If the papers say")
      }
      if (saver != null) {
        RowDivider()
        Box(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) { SwitchRow(saver.label, taxSaver, { taxSaver = it }, description = "Shows when the money can be taken out.") }
      }
    }

    // The usual ones for this type, then whatever else its papers had.
    val labels = (detailLabels(type) + info.map { it.first }).distinctBy { it.lowercase() }
    if (labels.isNotEmpty()) FormPanel("Key details") {
      labels.forEachIndexed { i, label ->
        if (i > 0) RowDivider()
        FormRow(label, info.find { it.first.equals(label, true) }?.second ?: "", { v ->
          val rest = info.filterNot { it.first.equals(label, true) }
          infoText = infoJson(labels.mapNotNull { l -> if (l == label) l to v else rest.find { it.first.equals(l, true) } }).toString()
        })
      }
    }

    FormSection { Field("Notes", notes, { notes = it }, multiline = true, placeholder = "Nominee, anything to remember") }
  }
}

/** Investment kinds: the ones people add most as cards, then the rest by family. */
private val CHOICES = TypeChoices(
  INVESTMENT_TYPE_OPTIONS, listOf("fd", "mutual_fund", "stock", "gold", "ppf", "rd", "chit"),
  listOf(
    "Deposits" to listOf("fd", "rd", "corporate_fd"), "Post office & small savings" to listOf("po_td", "po_mis", "nsc", "kvp", "scss", "ssy"),
    "Retirement" to listOf("ppf", "epf", "nps", "apy"), "Market" to listOf("mutual_fund", "stock", "etf", "reit", "invit", "bond", "us_stock", "esop"),
    "Gold & silver" to listOf("gold", "digital_gold", "sgb", "silver"), "Insurance" to listOf("lic", "ulip"),
  ),
  INVESTMENT_TYPE_COLOR, "Search, like PPF or gold bond",
)

/** Step one of a new investment. The form for that kind takes its place, so Save goes back to where this began. */
@Composable
fun InvestmentTypeScreen(@Suppress("UNUSED_PARAMETER") p: Params) = TypePage(CHOICES, "New investment") { router.replace("/investment-form", "type" to it) }

/**
 * What the numbers typed so far add up to, as they're typed: a deposit's value at maturity on a gauge from start to
 * end, what each interest payout brings, the price paid per unit, or a chit's length and cost.
 */
@Composable
private fun Preview(
  type: String, amount: Double, rate: Double?, units: Double?, start: Long, maturity: Long?, payout: String, schedule: Schedule?, today: Double?, months: Int?, book: RateBook?, installment: Double?, now: Long,
) {
  val comp = remember(type, payout) { compoundingFor(Investment(type = type, name = "", details = Details().apply { this.payout = payout }.toString())) }
  val grows = (book != null || (rate != null && rate > 0)) && maturity != null && maturity > start && comp != null
  val end = if (grows && comp != "none" && (amount > 0 || schedule != null)) maturityValue(
    if (amount > 0) listOf(Flow(defaultInflowKind(type), start, amount)) else emptyList(), rate ?: 0.0, comp!!, maturity!!,
    if (schedule != null) dueDates(schedule, maxOf(now, start), maturity - 1).map { CashFlow(schedule.amount, it) } else emptyList(), book,
  ) else null
  val putIn = amount + if (schedule != null && maturity != null) dueDates(schedule, maxOf(now, start), maturity - 1).size * schedule.amount else 0.0
  val perYear = when (payout) { "monthly" -> 12; "quarterly" -> 4; "yearly" -> 1; else -> 0 }

  when {
    end != null && end.isFinite() -> Panel(gap = 12.dp) {
      Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
        Reading("At maturity", "≈${money(end)}", Modifier.weight(1.2f))
        Reading("It earns", "+${money(end - putIn)}", Modifier.weight(1f), theme.success)
      }
      TickGauge((now - start).toDouble() / (maturity!! - start), theme.brass)
      Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        Text(dateLabel(start), variant = Variant.Caption)
        if (today != null && now - start >= 86_400_000L) Text("≈${money(today)} today", variant = Variant.Caption, weight = 500, tone = Tone.Success)
        Text(dateLabel(maturity), variant = Variant.Caption)
      }
    }
    comp == "none" && perYear > 0 && amount > 0 && rate != null && rate > 0 -> Panel {
      Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
        Reading("You get ${payout.lowercase()}", "≈${money(amount * rate / 100 / perYear)}", Modifier.weight(1.2f), theme.success)
        Reading("A year", "≈${money(amount * rate / 100)}", Modifier.weight(1f))
      }
    }
    usesUnits(type) && amount > 0 && units != null && units > 0 -> Panel { Reading(if (usesGrams(type)) "Price a gram" else "Price a unit", money(amount / units, true), Modifier.fillMaxWidth()) }
    type == "chit" && months != null && months >= 2 && installment != null && installment > 0 -> Panel {
      Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
        Reading("Most you’d pay", money(installment * months), Modifier.weight(1.2f))
        Reading("Ends", dateLabel(chitAddMonths(start, months - 1)), Modifier.weight(1f))
      }
    }
    comp != null && comp != "none" && usesMaturity(type) && amount > 0 -> Text(
      if (rate == null && book == null) "Add the interest rate${if (maturity == null) " and maturity date" else ""} to see what it grows to." else "Add the maturity date to see what it grows to.", variant = Variant.Small,
    )
  }
}
