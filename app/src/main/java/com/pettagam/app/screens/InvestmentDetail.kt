package com.pettagam.app.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import com.pettagam.app.components.SplitBar
import com.pettagam.app.components.TickGauge
import com.pettagam.app.ui.Headline
import com.pettagam.app.ui.Reading
import com.pettagam.app.ui.Tone
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pettagam.app.App
import com.pettagam.app.ai.aiExplainInvestment
import com.pettagam.app.components.AccountPicker
import com.pettagam.app.components.AiNote
import com.pettagam.app.components.ChitPanel
import com.pettagam.app.db.EntryInput
import com.pettagam.app.db.INVESTMENT_TYPE_LABELS
import com.pettagam.app.db.InvestmentEntry
import com.pettagam.app.db.deleteEntry
import com.pettagam.app.db.deleteInvestment
import com.pettagam.app.db.getInvestment
import com.pettagam.app.db.holdingOf
import com.pettagam.app.db.listAccounts
import com.pettagam.app.db.listInvestmentEntries
import com.pettagam.app.db.returnOf
import com.pettagam.app.db.saveEntry
import com.pettagam.app.db.useLiveQuery
import com.pettagam.app.invest.hasLivePrice
import com.pettagam.app.invest.refreshPrices
import com.pettagam.app.lib.CashFlow
import com.pettagam.app.lib.EVERY_LABEL
import com.pettagam.app.lib.Flow
import com.pettagam.app.lib.PAYOUTS
import com.pettagam.app.lib.addMonths
import com.pettagam.app.lib.compoundingFor
import com.pettagam.app.lib.dateLabel
import com.pettagam.app.lib.defaultInflowKind
import com.pettagam.app.lib.dueDates
import com.pettagam.app.lib.haptic
import com.pettagam.app.lib.maturityValue
import com.pettagam.app.lib.money
import com.pettagam.app.lib.nextDue
import com.pettagam.app.lib.parseDate
import com.pettagam.app.lib.parseDetails
import com.pettagam.app.lib.pct
import com.pettagam.app.lib.taxSaverOf
import com.pettagam.app.lib.toFixed
import com.pettagam.app.lib.toInputDate
import com.pettagam.app.lib.scheduleOf
import com.pettagam.app.lib.usesGrams
import com.pettagam.app.lib.usesUnits
import com.pettagam.app.nav.Params
import com.pettagam.app.nav.StackOptions
import com.pettagam.app.nav.router
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.Card
import com.pettagam.app.ui.Chips
import com.pettagam.app.ui.Choice
import com.pettagam.app.ui.DateField
import com.pettagam.app.ui.DialogButton
import com.pettagam.app.ui.Divider
import com.pettagam.app.ui.Field
import com.pettagam.app.ui.ListRow
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.SegmentedControl
import com.pettagam.app.ui.SwitchRow
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.dialog
import com.pettagam.app.ui.toast
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToLong

private val KINDS = listOf(
  Choice("buy", "Buy"),
  Choice("contribution", "Installment / SIP"),
  Choice("sell", "Sell / Redeem"),
  Choice("payout", "Maturity / payout"),
  Choice("dividend", "Dividend"),
  Choice("interest", "Interest"),
)
private val LABEL: Map<String, String> = KINDS.associate { it.value to it.label } + ("valuation" to "Value update")
private val MONEY_IN = listOf("buy", "contribution")

/** JS `Number(s.replace(/,/g, ''))` for a non-blank field (NaN for junk), null when blank. */
private fun num(s: String): Double? = if (s.isBlank()) null else s.replace(",", "").trim().toDoubleOrNull() ?: Double.NaN
/** JS truthiness of a number. */
private fun Double?.truthy() = this != null && this != 0.0 && !isNaN()
/** JS String(n). */
private fun str(n: Double) = java.math.BigDecimal.valueOf(n).stripTrailingZeros().toPlainString()
/** JS `+n.toFixed(4)`. */
private fun fix4(n: Double) = str(toFixed(n, 4).toDouble())

@Composable
fun InvestmentDetailScreen(p: Params) {
  val id = p["id"] ?: ""
  val inv = useLiveQuery(listOf("investments"), id) { d -> getInvestment(d, id) }.data
  val entries = useLiveQuery(listOf("investment_entries"), id) { d -> listInvestmentEntries(d, id) }.data
  val accounts = useLiveQuery(listOf("accounts")) { d -> listAccounts(d) }.data

  // Value update
  var value by rememberSaveable { mutableStateOf("") }
  var per by rememberSaveable { mutableStateOf("unit") }
  // Entry form (add, or edit the one tapped in History)
  // The id survives rotation with the rest of the form, so an edit never turns into a second, new entry.
  var editingId by rememberSaveable { mutableStateOf<String?>(null) }
  var kind by rememberSaveable { mutableStateOf<String?>(null) }
  var amount by rememberSaveable { mutableStateOf("") }
  var units by rememberSaveable { mutableStateOf("") }
  var date by rememberSaveable { mutableStateOf(toInputDate(System.currentTimeMillis())) }
  var linked by rememberSaveable { mutableStateOf(false) }
  var accountId by rememberSaveable { mutableStateOf<String?>(null) }
  var busy by remember { mutableStateOf(false) }
  var refreshing by remember { mutableStateOf(false) }
  val now = remember { System.currentTimeMillis() }

  if (inv == null) {
    Screen { Text("Loading…", variant = Variant.Muted) }
    return
  }

  val list = entries ?: emptyList()
  val editing = editingId?.let { eid -> list.find { it.id == eid } }
  val isChit = inv.type == "chit"
  val unitType = usesUnits(inv.type)
  val unitWord = if (usesGrams(inv.type)) "gram" else "unit"
  val unitShort = if (usesGrams(inv.type)) "g" else "units"
  val h = holdingOf(inv, list, now)
  val unrealised = h.value - h.invested
  val live = hasLivePrice(inv)
  val activeKind = kind ?: defaultInflowKind(inv.type)
  fun accountName(aid: String?) = accounts?.find { it.id == aid }?.name

  fun resetForm() {
    editingId = null
    kind = null
    amount = ""
    units = ""
    date = toInputDate(System.currentTimeMillis())
    linked = false
    accountId = null
  }

  fun startEdit(e: InvestmentEntry) {
    if (e.kind == "valuation") {
      return dialog(
        "Value update", "${money(e.amount, true)} on ${dateLabel(e.date)}",
        listOf(DialogButton("Keep", "cancel"), DialogButton("Delete", "destructive") { App.scope.launch { deleteEntry(App.db, e) } }),
      )
    }
    haptic.selection()
    editingId = e.id
    kind = e.kind
    amount = str(e.amount)
    units = if (e.units.truthy()) str(e.units!!) else ""
    date = toInputDate(e.date)
    linked = e.accountId != null && e.accountId != ""
    accountId = e.accountId
  }

  fun submit() {
    val amt = num(amount)
    val u = num(units)
    val whenMs = parseDate(date)
    if (!amt.truthy() || !(amt!! > 0 && amt < 1e12)) return dialog("Enter an amount")
    if (u != null && !(u > 0 && u < 1e12)) return dialog("${if (usesGrams(inv.type)) "Grams" else "Units"} should be a positive number")
    if (whenMs == null) return dialog("Pick a valid date")
    if (unitType && activeKind == "sell" && h.units.truthy() && !u.truthy()) {
      return dialog("How many ${unitWord}s did you sell?", "Needed to work out the cost of what you sold and the profit on it.")
    }
    if (linked && accountId == null) return dialog(if (activeKind in MONEY_IN) "Pick the account you paid from" else "Pick the account it went into")
    val ed = editing
    busy = true
    App.scope.launch {
      try {
        saveEntry(
          App.db, inv,
          EntryInput(
            id = ed?.id, kind = activeKind, date = whenMs, amount = amt!!, units = if (unitType) u else null, note = ed?.note,
            accountId = if (linked) accountId else null,
          ),
        )
        haptic.success()
        toast.success(if (ed != null) "Entry updated" else "Entry added", if (linked) "Also recorded in ${accountName(accountId)}" else null)
        resetForm()
      } finally {
        busy = false
      }
    }
  }

  fun removeEditing() = dialog(
    "Delete entry?",
    if (editing?.txnId != null) "Its entry in your account goes too (an imported bank SMS stays, as a normal transaction)." else null,
    listOf(
      DialogButton("Cancel", "cancel"),
      DialogButton("Delete", "destructive") {
        editing?.let { e ->
          App.scope.launch {
            deleteEntry(App.db, e)
            resetForm()
          }
        }
      },
    ),
  )

  fun updateValue() {
    val n = num(value)
    if (!n.truthy() || !(n!! > 0 && n < 1e12)) return dialog(if (per == "unit" && unitType) "Enter the price per $unitWord" else "Enter the value")
    val hu = h.units
    val byUnit = unitType && per == "unit" && hu.truthy()
    App.scope.launch {
      saveEntry(
        App.db, inv,
        EntryInput(kind = "valuation", date = System.currentTimeMillis(), amount = if (byUnit) n!! * hu!! else n!!, units = if (unitType) hu else null, note = null, accountId = null),
      )
      haptic.success()
      value = ""
    }
  }

  fun refresh() {
    refreshing = true
    App.scope.launch {
      val n = runCatching { refreshPrices(App.db, true) }.getOrDefault(0)
      refreshing = false
      if (n != 0) toast.success("Price updated")
      else toast.info("Couldn’t get a new price", "You may be offline. The last price stays.")
    }
  }

  fun removeInvestment() = dialog(
    "Delete investment?", "It goes with all its entries. Payments recorded in your accounts stay there.",
    listOf(
      DialogButton("Cancel", "cancel"),
      DialogButton("Delete", "destructive") {
        App.scope.launch {
          deleteInvestment(App.db, inv)
          router.back()
        }
      },
    ),
  )

  val comp = compoundingFor(inv)
  val plan = parseDetails(inv)
  val schedule = plan.schedule
  val kindOfPlan = scheduleOf(inv.type)
  val yearly = returnOf(list, h.value, now)
  // Estimated value at maturity, for deposits that compound: today's money plus installments still to come.
  val md = inv.maturityDate
  val rate = inv.interestRate
  val atMaturity =
    if (!isChit && md != null && md != 0L && md > now && rate != null && rate != 0.0 && comp != null && comp != "none") {
      maturityValue(
        list.map { Flow(it.kind, it.date, it.amount, it.units) }, rate = rate, compounding = comp, maturity = md,
        upcoming = if (schedule != null) dueDates(schedule, now, md - 1).map { CashFlow(schedule.amount, it) } else emptyList(),
      )
    } else null
  val saver = if (plan.taxSaver == true) taxSaverOf(inv.type) else null
  val ins = list.filter { it.kind == "buy" || it.kind == "contribution" }
  val firstIn = ins.minOfOrNull { it.date }
  val lastIn = ins.maxOfOrNull { it.date } ?: 0L
  val lockLine = when {
    saver == null -> null
    // No start date and no entries: there's nothing to count the lock-in from.
    inv.type == "fd" -> (inv.startDate?.takeIf { it != 0L } ?: firstIn)?.let { "Tax-saver: locked until ${dateLabel(addMonths(it, 60))}" }
    lastIn != 0L && firstIn != null ->
      "ELSS: each installment is locked for 3 years. The first frees on ${dateLabel(addMonths(firstIn, 36))}, the latest on ${dateLabel(addMonths(lastIn, 36))}"
    else -> null
  }
  val facts = listOfNotNull(
    if (schedule != null && kindOfPlan != null) "${kindOfPlan.label} ${money(schedule.amount)} ${EVERY_LABEL[schedule.every]?.lowercase()} · next ${dateLabel(nextDue(schedule, now))}" else null,
    if (!plan.payout.isNullOrEmpty() && plan.payout != "cumulative") "Interest paid out ${PAYOUTS.find { it.value == plan.payout }?.label?.lowercase()}" else null,
    if (!plan.purity.isNullOrEmpty()) "${plan.purity} gold" else null,
    lockLine,
  )
  val basisLine = when (h.basis) {
    "price" -> "${if (live) "Market price" else "Price"} ${money(h.price!!, true)} a $unitWord${if (h.asOf.let { it != null && it != 0L }) " · ${dateLabel(h.asOf!!)}" else ""}"
    "rate" -> "Estimated at ${str(rate ?: 0.0)}% a year, compounded $comp${if (md != null && md != 0L && md < now) ", to maturity" else ""}"
    "valuation" -> "Value you entered on ${dateLabel(h.asOf!!)}, plus money in and out since"
    else -> "Same as invested: add a value update when it changes"
  }

  Screen {
    StackOptions(
      title = inv.name,
      headerRight = { Button("Edit", { router.push("/investment-form", "id" to inv.id) }, size = ButtonSize.Sm, variant = ButtonVariant.Secondary) },
    )
    val kindLine = listOfNotNull(INVESTMENT_TYPE_LABELS[inv.type], inv.institution?.ifEmpty { null }).joinToString(" · ")
    Column(Modifier.fillMaxWidth().padding(bottom = 4.dp), Arrangement.spacedBy(14.dp)) {
      if (isChit) {
        Headline(kindLine, money(inv.currentValue), null, true, if (inv.currentValue > 0) "Installments paid, until you win the prize." else "Prized: the pot has been paid out to you.")
      } else {
        Headline(
          kindLine, money(h.value), "${if (unrealised >= 0) "+" else "−"}${money(abs(unrealised))}", unrealised >= 0,
          if (h.invested > 0) "${pct(unrealised / h.invested * 100)} overall" else null,
        )
        if (h.invested > 0 && unrealised != 0.0) {
          // Up: what you put in, then the gain on top. Down: what's left of it, then the loss.
          SplitBar(if (unrealised > 0) listOf(h.invested to theme.primary, unrealised to theme.success) else listOf(h.value to theme.primary, -unrealised to theme.danger))
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
          Reading("Put in", money(h.invested), Modifier.weight(1f), dot = theme.primary)
          if (yearly != null) Reading("A year (XIRR)", pct(yearly * 100), Modifier.weight(1f), if (yearly >= 0) theme.success else theme.danger)
          if (atMaturity.truthy()) Reading("At maturity", "≈${money(atMaturity!!)}", Modifier.weight(1f))
          if (h.realised != 0.0) Reading("Profit taken", "${if (h.realised >= 0) "+" else "−"}${money(abs(h.realised))}", Modifier.weight(1f), if (h.realised >= 0) theme.success else theme.danger)
          if (h.income != 0.0) Reading("Dividends", money(h.income), Modifier.weight(1f), theme.success)
        }
        Text(basisLine, variant = Variant.Small)
      }
    }

    // From the first rupee to maturity, with today's place on the way.
    val began = inv.startDate?.takeIf { it != 0L } ?: firstIn
    val hu = h.units
    if ((md != null && md != 0L) || facts.isNotEmpty() || (!isChit && hu != null)) Card(gap = 10.dp) {
      if (md != null && md != 0L) {
        if (began != null && md > began) {
          TickGauge((now - began).toDouble() / (md - began), theme.brass)
          Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Text(dateLabel(began), variant = Variant.Caption)
            Text("${if (md < now) "Matured" else "Matures"} ${dateLabel(md)}", variant = Variant.Caption, weight = 500, tone = Tone.Default)
          }
        } else Text("${if (md < now) "Matured" else "Matures"} ${dateLabel(md)}", variant = Variant.Small)
      }
      if (!isChit && hu != null) Text(
        "Holding ${fix4(hu)} $unitShort${if (hu > 0 && h.invested > 0) " · average cost ${money(h.invested / hu, true)}" else ""}", variant = Variant.Small, tabular = true,
      )
      for (f in facts) Text(f, variant = Variant.Small)
    }

    AiNote("Explain this investment") { aiExplainInvestment(inv, list) }

    if (isChit) ChitPanel(inv, list)

    if (!isChit && live) {
      Card {
        Text("Market price", variant = Variant.Heading)
        Text("Updated on its own when you open the app (fund NAVs once a day).", variant = Variant.Small)
        Button(if (refreshing) "Checking…" else "Check now", { refresh() }, size = ButtonSize.Sm, variant = ButtonVariant.Secondary, enabled = !refreshing, fullWidth = true)
      }
    }

    if (!isChit && !live) {
      val hu = h.units
      val perUnit = unitType && hu.truthy() && per == "unit"
      Card(gap = 12.dp) {
        Text(if (h.basis == "rate") "Correct the value" else "Update the value", variant = Variant.Heading)
        if (h.basis == "rate") Text("It grows on its own at the rate. Enter the value from a statement if it differs.", variant = Variant.Small)
        if (unitType && hu.truthy()) {
          SegmentedControl(listOf(Choice("unit", "Price per $unitWord"), Choice("total", "Total value")), per, { per = it })
        }
        val nv = num(value)
        Field(
          if (perUnit) "Price per $unitWord today" else "Value today", value, { value = it }, prefix = "₹", keyboard = KeyboardType.Decimal,
          placeholder = if (perUnit && h.price.truthy()) toFixed(h.price!!, 2) else floor(h.value + 0.5).roundToLong().toString(),
          hint = if (perUnit && nv.truthy()) "= ${money(nv!! * hu!!, true)} for ${fix4(hu)} $unitShort" else null,
        )
        Button("Save value", { updateValue() }, size = ButtonSize.Sm, fullWidth = true)
      }
    }

    Card(gap = 12.dp) {
      Text(if (editing != null) "Edit entry" else if (isChit) "Other entry (corrections)" else "Add entry", variant = Variant.Heading)
      Chips(KINDS, activeKind, { kind = it })
      Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Field("Amount", amount, { amount = it }, Modifier.weight(1f), prefix = "₹", keyboard = KeyboardType.Decimal, placeholder = "0")
        if (unitType && (activeKind in MONEY_IN || activeKind == "sell")) {
          Field(if (usesGrams(inv.type)) "Grams" else "Units", units, { units = it }, Modifier.weight(1f), keyboard = KeyboardType.Decimal, placeholder = "0")
        }
      }
      DateField("Date", date, { date = it })
      SwitchRow(
        if (activeKind in MONEY_IN) "Paid from one of my accounts" else "Received in one of my accounts", linked, { linked = it },
        description = "Records it in that account too, so its balance is right. Not counted as spending.",
      )
      if (linked) AccountPicker(if (activeKind in MONEY_IN) "Paid from" else "Received in", accounts ?: emptyList(), accountId, { accountId = it })
      Button(if (busy) "Saving…" else if (editing != null) "Save changes" else "Add entry", { submit() }, size = ButtonSize.Sm, enabled = !busy, fullWidth = true)
      if (editing != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Button("Cancel", { resetForm() }, Modifier.weight(1f), size = ButtonSize.Sm, variant = ButtonVariant.Secondary, fullWidth = true)
          Button("Delete", { removeEditing() }, Modifier.weight(1f), size = ButtonSize.Sm, variant = ButtonVariant.Danger, fullWidth = true)
        }
      }
    }

    Card {
      Text("History", variant = Variant.Heading)
      if (list.isEmpty()) Text("No entries yet.", variant = Variant.Muted)
      list.forEachIndexed { i, e ->
        Column {
          if (i > 0) Divider()
          ListRow(
            LABEL[e.kind] ?: e.kind,
            subtitle = listOfNotNull(
              dateLabel(e.date), if (e.units.truthy()) "${fix4(e.units!!)} $unitShort" else null, accountName(e.accountId), e.note?.ifEmpty { null },
            ).joinToString(" · "),
            right = money(e.amount, true),
            rightColor = if (e.kind == "valuation") theme.fgMuted else if (e.kind in MONEY_IN) theme.fg else theme.success,
            onPress = { startEdit(e) },
          )
        }
      }
      if (list.isNotEmpty()) Text("Tap an entry to change or delete it.", variant = Variant.Small)
    }

    Button("Delete investment", { removeInvestment() }, variant = ButtonVariant.Danger, fullWidth = true)
  }
}
