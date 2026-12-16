package com.pettagam.app.screens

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pettagam.app.App
import com.pettagam.app.components.AccountPicker
import com.pettagam.app.components.INVESTMENT_TYPE_OPTIONS
import com.pettagam.app.components.OptionPicker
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
import com.pettagam.app.ui.AmountInput
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.ui.Card
import com.pettagam.app.ui.Chips
import com.pettagam.app.ui.Choice
import com.pettagam.app.ui.DateField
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
private fun hasLink(l: Details) = (l.mfScheme ?: 0) != 0 || !l.coinId.isNullOrEmpty()

private fun sameLink(inv: Investment?, l: Details): Boolean {
  val o = if (inv != null) parseDetails(inv) else Details()
  return inv != null && o.mfScheme == l.mfScheme && o.coinId == l.coinId
}

@Composable
fun InvestmentFormScreen(p: Params) {
  val id = p["id"]
  var existing by remember { mutableStateOf<Investment?>(null) }
  var type by rememberSaveable { mutableStateOf("fd") }
  var name by rememberSaveable { mutableStateOf("") }
  var institution by rememberSaveable { mutableStateOf("") }
  var invested by rememberSaveable { mutableStateOf("") }
  var current by rememberSaveable { mutableStateOf("") }
  var quantity by rememberSaveable { mutableStateOf("") }
  var rate by rememberSaveable { mutableStateOf("") }
  val now = rememberSaveable { System.currentTimeMillis() }
  var start by rememberSaveable { mutableStateOf(toInputDate(now)) }
  var maturity by rememberSaveable { mutableStateOf("") }
  var chitValue by rememberSaveable { mutableStateOf("") }
  var months by rememberSaveable { mutableStateOf("") }
  var installment by rememberSaveable { mutableStateOf("") }
  var members by rememberSaveable { mutableStateOf("") }
  var commissionPct by rememberSaveable { mutableStateOf(str(CHIT_DEFAULTS.commissionPct)) }
  var gstPct by rememberSaveable { mutableStateOf(str(CHIT_DEFAULTS.gstPct)) }
  var paidCount by rememberSaveable { mutableStateOf("") }
  var notes by rememberSaveable { mutableStateOf("") }
  var linkJson by rememberSaveable { mutableStateOf("{}") }
  var linkName by rememberSaveable { mutableStateOf<String?>(null) }
  var payout by rememberSaveable { mutableStateOf("cumulative") }
  var planAmount by rememberSaveable { mutableStateOf("") }
  var planEvery by rememberSaveable { mutableStateOf("1") }
  var planNext by rememberSaveable { mutableStateOf("") }
  var purity by rememberSaveable { mutableStateOf<String?>(null) }
  var taxSaver by rememberSaveable { mutableStateOf(false) }
  var paidFrom by rememberSaveable { mutableStateOf(false) }
  var accountId by rememberSaveable { mutableStateOf<String?>(null) }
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

  fun onSave() {
    if (saving) return
    val planNextMs = if (planNext.isNotEmpty()) parseDate(planNext) else null
    val pa = num(planAmount)
    if (plan != null && pa != null && !(pa > 0 && planNextMs != null && planNextMs != 0L)) return toast.error("Enter the ${plan.label.lowercase()} amount and its next date")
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
          livePrice = null
          livePriceAt = null
        }
        this.payout = if (hasPayoutMode(type)) payout else null
        schedule = if (plan != null && pa.truthy() && planNextMs != null && planNextMs != 0L) Schedule(pa!!, planEvery.toInt(), planNextMs) else null
        this.purity = if (hasPurity(type)) purity else null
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
          maturityDate = maturityMs ?: chitEnd,
          details = details.toString(),
          notes = notes.trim().ifEmpty { null },
        ),
      )
      // New holding: record the initial amount as the first entry so history is complete, and (if
      // asked) in the account it was paid from. A different value today becomes a value update.
      val created = if (ex != null) null else getInvestment(db, newId)
      if (created != null && inv > 0) {
        saveEntry(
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

  val hasGrowth = usesUnits(type) || usesRate(type)

  Screen(footer = { Button(if (ex != null) "Save changes" else "Add investment", { onSave() }, size = ButtonSize.Lg, fullWidth = true) }) {
    StackOptions(title = if (ex != null) "Edit investment" else "New investment")
    OptionPicker(label = "Investment type", options = INVESTMENT_TYPE_OPTIONS, value = type, onChange = { type = it })

    // Amount: the number people come here to enter, same big entry as a transaction.
    Card(padded = false) {
      Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 20.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
        Text(if (type == "chit") "Paid so far" else "Amount invested", variant = Variant.Small)
        AmountInput(invested, { invested = it }, enabled = ex == null, label = "Amount invested in rupees")
        if (ex != null) Text("Updated from the entries on the investment screen", variant = Variant.Caption)
        else AnimatedVisibility(fdSuggestion != null, enter = ENTER, exit = EXIT) {
          Text("≈ ${money(fdSuggestion ?: 0.0)} today", variant = Variant.Small, weight = 500, tone = Tone.Success, tabular = true)
        }
      }
    }

    AnimatedVisibility(ex == null && type != "chit", enter = ENTER, exit = EXIT) {
      FormSection {
        SwitchRow(
          "Paid from one of my accounts", paidFrom, { paidFrom = it },
          description = "Records it in that account too, so its balance is right. Not counted as spending.",
        )
        if (paidFrom) AccountPicker("Paid from", accounts ?: emptyList(), accountId, { accountId = it })
      }
    }

    AnimatedVisibility(canLinkPrice(type), enter = ENTER, exit = EXIT) {
      FormSection(if (type == "mutual_fund") "Live NAV" else "Live price") {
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

    FormSection("Details") {
      Field(
        if (type == "chit") "Chit company / foreman" else if (type == "stock" || type == "mutual_fund") "Broker / AMC" else "Bank / institution",
        institution, { institution = it },
        placeholder = if (type == "chit") "Shriram, Margadarsi…" else if (type == "stock" || type == "mutual_fund") "Zerodha, Groww…" else "SBI, HDFC…",
      )
      Field("Name", name, { name = it }, placeholder = defaultName, hint = "Optional. Leave blank to use the name shown.")
    }

    AnimatedVisibility(type == "chit", enter = ENTER, exit = EXIT) {
      FormSection("Chit details") {
        Field(
          "Chit value", chitValue, { chitValue = it }, prefix = "₹", keyboard = KeyboardType.Decimal, placeholder = "0",
          hint = "Record each month’s auction and payment on the chit’s screen.",
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          Field("Months", months, { months = it }, Modifier.weight(1f), keyboard = KeyboardType.Number, placeholder = "20")
          Field(
            "Installment", installment, { installment = it }, Modifier.weight(1f), prefix = "₹", keyboard = KeyboardType.Decimal,
            placeholder = defaultInstallment?.toString() ?: "0", hint = "Full amount before dividend",
          )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          Field("Members", members, { members = it }, Modifier.weight(1f), keyboard = KeyboardType.Number, placeholder = months.ifEmpty { "Same as months" })
          Field("Commission %", commissionPct, { commissionPct = it }, Modifier.weight(1f), keyboard = KeyboardType.Decimal, hint = "Max ${str(MAX_COMMISSION_PCT)}%")
          Field("GST on comm. %", gstPct, { gstPct = it }, Modifier.weight(1f), keyboard = KeyboardType.Decimal)
        }
        if (ex == null) {
          Field(
            "Installments already paid", paidCount, { paidCount = it }, keyboard = KeyboardType.Number, placeholder = "0",
            hint = "If you’re adding a chit that’s already running: how many months the “Paid so far” amount covers. Set Start to the first installment’s date.",
          )
        }
      }
    }

    FormSection("Growth") {
      if (hasGrowth) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          if (usesUnits(type)) {
            Field(
              if (usesGrams(type)) "Grams" else "Units / shares", quantity, { quantity = it }, Modifier.weight(1f),
              keyboard = KeyboardType.Decimal, placeholder = "0", enabled = ex == null,
            )
          }
          if (usesRate(type)) Field("Interest (% p.a.)", rate, { rate = it }, Modifier.weight(1f), keyboard = KeyboardType.Decimal, placeholder = "7.1")
        }
      }
      if (ex != null) {
        Text("The value is worked out from the entries, prices and interest rate. Update it on the investment’s screen.", variant = Variant.Caption)
      } else if (isFdLike(type)) {
        Text("Its value grows on its own at the interest rate.", variant = Variant.Caption)
      } else {
        Field(
          "Current value", current, { current = it }, prefix = "₹", keyboard = KeyboardType.Decimal, placeholder = invested.ifEmpty { "Same as invested" },
          hint = if (canLinkPrice(type) && hasLink(link)) "Leave blank: the live price sets it." else "Leave blank if it hasn’t changed.",
        )
      }
    }

    AnimatedVisibility(hasPayoutMode(type), enter = ENTER, exit = EXIT) {
      FormSection("Interest paid") {
        Chips(PAYOUTS, payout, { payout = it })
        Text(
          if (payout == "cumulative") "Interest is added to the deposit and compounds until maturity."
          else "Interest goes to your bank; the deposit stays at what you put in. Record payouts as Interest entries.",
          variant = Variant.Caption,
        )
      }
    }

    AnimatedVisibility(plan != null, enter = ENTER, exit = EXIT) {
      val pl = plan ?: return@AnimatedVisibility
      FormSection(pl.label) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          Field("Amount", planAmount, { planAmount = it }, Modifier.weight(1f), prefix = "₹", keyboard = KeyboardType.Decimal, placeholder = "Optional")
          DateField("Next due", planNext, { planNext = it }, Modifier.weight(1f))
        }
        if (pl.every.size > 1) Chips(pl.every.map { Choice(it.toString(), EVERY_LABEL[it] ?: "") }, planEvery, { planEvery = it })
        Text(
          "Used for reminders${if (type == "rd") " and the maturity estimate" else ""}. Record each payment as an entry when it’s made.",
          variant = Variant.Caption,
        )
      }
    }

    AnimatedVisibility(hasPurity(type), enter = ENTER, exit = EXIT) {
      FormSection("Purity") {
        Chips(listOf("24K", "22K", "18K").map { Choice(it, it) }, purity, { purity = it })
      }
    }

    AnimatedVisibility(saver != null, enter = ENTER, exit = EXIT) {
      val sv = saver ?: return@AnimatedVisibility
      FormSection {
        SwitchRow(sv.label, taxSaver, { taxSaver = it }, description = "Shows when the money can be taken out.")
      }
    }

    FormSection("Dates") {
      Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        DateField("Start", start, { start = it }, Modifier.weight(1f))
        if (usesMaturity(type)) DateField("Matures on", maturity, { maturity = it }, Modifier.weight(1f))
      }
    }

    FormSection("Notes") {
      Field("Folio no., nominee, etc.", notes, { notes = it }, multiline = true, placeholder = "Optional")
    }
  }
}
