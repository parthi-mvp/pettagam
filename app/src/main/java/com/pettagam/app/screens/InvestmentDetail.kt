package com.pettagam.app.screens

import com.pettagam.app.ui.pressable
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.style.TextAlign
import com.pettagam.app.App
import com.pettagam.app.ai.aiExplainInvestment
import com.pettagam.app.components.AiNote
import com.pettagam.app.components.ChitPanel
import com.pettagam.app.components.Icon
import com.pettagam.app.components.SplitBar
import com.pettagam.app.components.TickGauge
import com.pettagam.app.db.INVESTMENT_TYPE_LABELS
import com.pettagam.app.db.Investment
import com.pettagam.app.db.InvestmentEntry
import com.pettagam.app.db.deleteEntry
import com.pettagam.app.db.deleteInvestment
import com.pettagam.app.db.getInvestment
import com.pettagam.app.db.hasKnownValue
import com.pettagam.app.db.holdingOf
import com.pettagam.app.db.listAccounts
import com.pettagam.app.db.listInvestmentEntries
import com.pettagam.app.db.recordIncome
import com.pettagam.app.db.returnOf
import com.pettagam.app.db.save
import com.pettagam.app.db.useLiveQuery
import com.pettagam.app.invest.hasLivePrice
import com.pettagam.app.invest.pricedByKite
import com.pettagam.app.invest.refreshPrices
import com.pettagam.app.lib.CashFlow
import com.pettagam.app.lib.EVERY_LABEL
import com.pettagam.app.lib.Flow
import com.pettagam.app.lib.PAYOUTS
import com.pettagam.app.lib.Schedule
import com.pettagam.app.lib.UNIT_KINDS
import com.pettagam.app.lib.addMonths
import com.pettagam.app.lib.calendarOf
import com.pettagam.app.lib.compoundingFor
import com.pettagam.app.lib.dateLabel
import com.pettagam.app.lib.dayMonth
import com.pettagam.app.lib.dueDates
import com.pettagam.app.lib.haptic
import com.pettagam.app.lib.incomeOf
import com.pettagam.app.lib.isInsurance
import com.pettagam.app.lib.kindLabel
import com.pettagam.app.lib.maturityValue
import com.pettagam.app.lib.missedIncome
import com.pettagam.app.lib.money
import com.pettagam.app.lib.nextDue
import com.pettagam.app.lib.officialRate
import com.pettagam.app.lib.parseDetails
import com.pettagam.app.lib.pct
import com.pettagam.app.lib.rateBook
import com.pettagam.app.lib.returnIfKept
import com.pettagam.app.lib.scheduleOf
import com.pettagam.app.lib.taxSaverOf
import com.pettagam.app.lib.toFixed
import com.pettagam.app.lib.totalPayments
import com.pettagam.app.lib.usesGrams
import com.pettagam.app.lib.usesUnits
import com.pettagam.app.nav.Params
import com.pettagam.app.nav.StackOptions
import com.pettagam.app.nav.router
import com.pettagam.app.theme.FontFigures
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.Card
import com.pettagam.app.ui.CardVariant
import com.pettagam.app.ui.DialogButton
import com.pettagam.app.ui.Divider
import com.pettagam.app.ui.ListRow
import com.pettagam.app.ui.Panel
import com.pettagam.app.ui.Reading
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.SectionTitle
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.dialog
import com.pettagam.app.ui.rememberSheetRef
import com.pettagam.app.ui.tap
import com.pettagam.app.ui.toast
import kotlin.math.abs

/** JS truthiness of a number. */
private fun Double?.truthy() = this != null && this != 0.0 && !isNaN()

/** One investment: what it's worth, what's waiting, the figures behind it, its dates, and every entry. Changes happen in sheets. */
@Composable
fun InvestmentDetailScreen(p: Params) {
  val id = p["id"] ?: ""
  val inv = useLiveQuery(listOf("investments"), id) { d -> getInvestment(d, id) }.data
  val entries = useLiveQuery(listOf("investment_entries"), id) { d -> listInvestmentEntries(d, id) }.data
  val accounts = useLiveQuery(listOf("accounts")) { d -> listAccounts(d) }.data
  val entrySheet = rememberSheetRef()
  val valueSheet = rememberSheetRef()
  var editing by remember { mutableStateOf<InvestmentEntry?>(null) }
  var refreshing by remember { mutableStateOf(false) }
  val now = remember { System.currentTimeMillis() }

  if (inv == null) {
    Screen { Text("Loading…", variant = Variant.Muted) }
    return
  }

  val list = entries ?: emptyList()
  val isChit = inv.type == "chit"
  val policy = isInsurance(inv.type)
  val unitType = usesUnits(inv.type)
  val unitWord = if (usesGrams(inv.type)) "gram" else "unit"
  val unitShort = if (usesGrams(inv.type)) "g" else "units"
  val h = holdingOf(inv, list, now)
  val unrealised = h.value - h.invested
  val live = hasLivePrice(inv)
  fun accountName(aid: String?) = accounts?.find { it.id == aid }?.name

  fun openEntry(e: InvestmentEntry?) {
    if (e?.kind == "valuation") return dialog(
      "Value update", "${money(e.amount, true)} on ${dateLabel(e.date)}",
      listOf(DialogButton("Keep", "cancel"), DialogButton("Delete", "destructive") { App.scope.launch { deleteEntry(App.db, e) } }),
    )
    editing = e
    entrySheet.present()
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
  val book = rateBook(inv.type, rate, plan.rateFrom)
  val income = plan.income
  val incomeName = incomeOf(inv.type)?.label ?: "Income"
  val missed = if (income == null || entries == null) emptyList() else missedIncome(income, list.filter { it.kind == "interest" || it.kind == "dividend" }.map { it.date }, now)
  val atMaturity =
    if (!isChit && md != null && md != 0L && md > now && (book != null || (rate != null && rate != 0.0 && comp != null && comp != "none"))) {
      maturityValue(
        list.map { Flow(it.kind, it.date, it.amount, it.units) }, rate = rate ?: 0.0, compounding = comp ?: "none", maturity = md, book = book,
        upcoming = if (schedule != null) dueDates(schedule, now, md - 1).map { CashFlow(schedule.amount, it) } else emptyList(),
      )
    } else null
  // What the papers say it pays beats an estimate, and tells the return if it's kept to the end.
  val pays = plan.maturityAmount?.takeIf { !isChit && md != null && md > now }
  val kept = if (pays == null) null else returnIfKept(
    list.map { Flow(it.kind, it.date, it.amount, it.units) }, if (schedule != null) dueDates(schedule, now, md!! - 1).map { CashFlow(schedule.amount, it) } else emptyList(), pays, md!!,
    if (income != null) dueDates(income, now, md).map { CashFlow(income.amount, it) } else emptyList(),
  )
  val saver = if (plan.taxSaver == true) taxSaverOf(inv.type) else null
  val ins = list.filter { it.kind == "buy" || it.kind == "contribution" }
  val firstIn = ins.minOfOrNull { it.date }
  val lastIn = ins.maxOfOrNull { it.date } ?: 0L
  val began = inv.startDate?.takeIf { it != 0L } ?: firstIn
  val hu = h.units

  // What goes in, what comes out, and until when it's locked: a label and its value each.
  val planned = buildList {
    if (schedule != null && kindOfPlan != null) {
      add(kindOfPlan.label to "${money(schedule.amount)} ${EVERY_LABEL[schedule.every]?.lowercase()}")
      add("Next one" to (nextDue(schedule, now)?.let(::dateLabel) ?: "All paid"))
      schedule.last?.let { last ->
        val left = dueDates(schedule, now, last).size
        val total = totalPayments(schedule, began ?: schedule.next)
        if (left > 0) add(if (total == ins.size + left) "Paid so far" to "${ins.size} of $total" else "Still to pay" to "$left")
        add("Last one" to dateLabel(last))
      }
    }
    if (income != null) {
      add("Pays you" to "${money(income.amount, income.amount % 1 != 0.0)} ${EVERY_LABEL[income.every]?.lowercase()}")
      add("Next ${incomeName.lowercase()}" to (nextDue(income, now)?.let(::dateLabel) ?: "All paid"))
    } else if (!plan.payout.isNullOrEmpty() && plan.payout != "cumulative") add("Interest paid" to (PAYOUTS.find { it.value == plan.payout }?.label ?: ""))
    when {
      inv.type == "ulip" -> began?.let { addMonths(it, 60) }?.let { if (it > now) add("Locked until" to dateLabel(it)) }
      saver == null -> Unit
      // No start date and no entries: there's nothing to count the lock-in from.
      inv.type == "fd" -> began?.let { add("Tax-saver, locked until" to dateLabel(addMonths(it, 60))) }
      firstIn != null -> { add("ELSS, first unlocks" to dateLabel(addMonths(firstIn, 36))); if (lastIn != firstIn) add("Latest unlocks" to dateLabel(addMonths(lastIn, 36))) }
    }
  }
  val incomeTotal = if (policy) "Paid to you" else if (inv.type == "real_estate") "Rent received" else if (inv.type == "nps" || inv.type == "apy") "Pension received" else if (list.none { it.kind == "dividend" }) "Interest received" else "Dividends"
  val basisLine = when (h.basis) {
    "price" -> "${if (live) "Market price" else "At"} ${money(h.price!!, true)} a $unitWord${if (h.asOf.let { it != null && it != 0L }) ", ${dateLabel(h.asOf!!)}" else ""}"
    "rate" -> if (book != null) "Estimated at each year’s official rate, ${plainNumber(book.at(now))}% now, credited every March" + (if (rate != null && rate != officialRate(inv.type)) " (with the rate you entered)" else "")
    else "Estimated at ${plainNumber(rate ?: 0.0)}% a year, compounded $comp${if (md != null && md != 0L && md < now) ", to maturity" else ""}"
    "valuation" -> "Value you entered on ${dateLabel(h.asOf!!)}, plus money in and out since"
    else -> if (pays != null) "This is what you’ve paid in. It pays ${money(pays)} only at maturity; stopping early usually pays less."
    else if (policy) "This is what you’ve paid in, not what it would fetch today. Stopping early usually pays less." else if (income != null) "Your money stays the same; the ${incomeName.lowercase()} is paid to you." else "This is what you’ve put in. Update the value when it changes."
  }

  EntrySheet(entrySheet, inv, h, editing, accounts ?: emptyList())
  ValueSheet(valueSheet, inv, h)

  Screen {
    StackOptions(title = inv.name, headerRight = { Button("Edit", { router.push("/investment-form", "id" to inv.id) }, size = ButtonSize.Sm, variant = ButtonVariant.Tinted, icon = "settings") })

    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
      InvestmentMark(inv)
      Column(Modifier.weight(1f)) {
        Text(INVESTMENT_TYPE_LABELS[inv.type] ?: inv.type, weight = 600, maxLines = 1)
        inv.institution?.ifEmpty { null }?.let { Text(it, variant = Variant.Small, maxLines = 1) }
      }
    }
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
      Text(money(if (isChit) inv.currentValue else h.value), Modifier.fillMaxWidth(), weight = 600, px = 46, line = 54, letterSpacing = -1.6, family = FontFigures, fit = true)
      if (!isChit && h.invested > 0 && unrealised != 0.0) {
        val up = unrealised > 0
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
          Text(
            "${if (up) "+" else "−"}${money(abs(unrealised))}", Modifier.background(if (up) theme.successSoft else theme.dangerSoft, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp),
            Variant.Small, weight = 600, color = if (up) theme.successFg else theme.dangerFg,
          )
          Text("${pct(unrealised / h.invested * 100)} overall", variant = Variant.Small, tabular = true)
        }
        // Up: what you put in, then the gain on top. Down: what's left of it, then the loss.
        SplitBar(if (up) listOf(h.invested to theme.primary, unrealised to theme.success) else listOf(h.value to theme.primary, -unrealised to theme.danger))
      }
      Text(if (!isChit) basisLine else if (inv.currentValue > 0) "Installments paid, until you win the prize." else "Prized: the pot has been paid out to you.", variant = Variant.Small)
    }

    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), Arrangement.spacedBy(10.dp)) {
      Button(if (isChit) "Other entry" else "Add entry", { openEntry(null) }, Modifier.weight(1f), icon = "plus", variant = if (isChit) ButtonVariant.Secondary else ButtonVariant.Primary)
      if (!isChit) when {
        pricedByKite(inv) -> Button("Open Kite", { router.push("/settings/kite") }, Modifier.weight(1f), ButtonVariant.Secondary)
        live -> Button("Check price", { refresh() }, Modifier.weight(1f), ButtonVariant.Secondary, loading = refreshing)
        else -> Button(if (h.basis == "rate") "Correct value" else "Update value", { valueSheet.present() }, Modifier.weight(1f), ButtonVariant.Secondary)
      }
    }

    if (income != null && missed.isNotEmpty()) Waiting(inv, income, incomeName, missed, now)

    if (isChit) ChitPanel(inv, list)

    // The figures behind the value, two to a row.
    val figures = buildList<Triple<String, String, Color?>> {
      if (isChit) return@buildList
      if (unrealised != 0.0) add(Triple("Put in", money(h.invested), null)) // else it's the headline
      if (h.income != 0.0) add(Triple(incomeTotal, money(h.income), theme.success))
      if (yearly != null && hasKnownValue(inv.type, list) && (h.basis != "cost" || h.realised != 0.0 || h.income != 0.0)) add(Triple("Return a year", pct(yearly * 100), if (yearly >= 0) theme.success else theme.danger))
      if (h.realised != 0.0) add(Triple("Profit taken", "${if (h.realised >= 0) "+" else "−"}${money(abs(h.realised))}", if (h.realised >= 0) theme.success else theme.danger))
      if (hu != null) {
        add(Triple(if (unitWord == "gram") "Weight" else "Holding", "${fix4(hu)} $unitShort", null))
        if (hu > 0 && h.invested > 0) add(Triple("Average cost", money(h.invested / hu, true), null))
      }
      if (pays != null) add(Triple("Pays at maturity", money(pays), null)) else if (atMaturity.truthy()) add(Triple("At maturity, about", money(atMaturity!!), null))
      if (kept != null) add(Triple("If kept to maturity", "${toFixed(kept * 100, 1)}% a year", null))
    }
    if (figures.isNotEmpty()) Panel(gap = 16.dp) {
      for (pair in figures.chunked(2)) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
        for ((label, value, color) in pair) Reading(label, value, Modifier.weight(1f), color)
        if (pair.size == 1) Box(Modifier.weight(1f))
      }
      if (kept != null && h.income > 0 && income == null) Text("The return doesn’t count payouts still to come.", variant = Variant.Caption)
    }

    val matures = md != null && md != 0L
    if (matures || planned.isNotEmpty()) {
      SectionTitle(if (schedule != null || income != null) "Payments and dates" else "Dates", Modifier.padding(top = 10.dp))
      Panel(gap = 4.dp) {
        // From the first rupee to maturity, with today's place on the way.
        if (matures && began != null && md!! > began) {
          TickGauge((now - began).toDouble() / (md - began), theme.brass)
          Row(Modifier.fillMaxWidth().padding(bottom = if (planned.isEmpty()) 0.dp else 8.dp), Arrangement.SpaceBetween) {
            Text("Started ${dateLabel(began)}", variant = Variant.Caption)
            Text("${if (md < now) "Matured" else "Matures"} ${dateLabel(md)}", variant = Variant.Caption, weight = 500, tone = Tone.Default)
          }
        } else if (matures) Line(if (md!! < now) "Matured" else "Matures", dateLabel(md))
        planned.forEachIndexed { i, (label, value) -> if (i > 0 || matures) Divider(); Line(label, value) }
      }
    }

    val about = listOfNotNull(plan.purity?.ifEmpty { null }?.let { "Purity" to it }) + plan.info
    if (about.isNotEmpty() || !inv.notes.isNullOrBlank()) {
      SectionTitle("Key details", Modifier.padding(top = 10.dp))
      Panel(gap = 4.dp) {
        about.forEachIndexed { i, (label, value) -> if (i > 0) Divider(); Line(label, value) }
        if (!inv.notes.isNullOrBlank()) { if (about.isNotEmpty()) Divider(); Text(inv.notes, Modifier.padding(vertical = 8.dp), Variant.Small) }
      }
    }

    AiNote("Explain this investment") { aiExplainInvestment(inv, list) }

    History(inv, list, unitShort, ::accountName) { openEntry(it) }

    Box(Modifier.fillMaxWidth().tap { removeInvestment() }.padding(vertical = 14.dp), Alignment.Center) { Text("Delete investment", variant = Variant.Label, tone = Tone.Danger) }
  }
}

/** A label and its value on one line; a long value wraps on its own side. */
@Composable
private fun Line(label: String, value: String) = Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
  Text(label, Modifier.weight(1f), Variant.Small)
  Text(value, Modifier.weight(1.2f), weight = 500, tone = Tone.Default, align = TextAlign.End, tabular = true)
}

/** Regular income whose day has come and that has no entry yet. */
@Composable
private fun Waiting(inv: Investment, income: Schedule, name: String, missed: List<Long>, now: Long) {
  fun add(days: List<Long>) = App.scope.launch {
    val n = days.count { recordIncome(App.db, inv, it, income.amount) }
    haptic.success()
    toast.success(if (days.size == 1) "Added" else "${days.size} added", if (n > 0) "Linked to ${if (n == 1) "its bank entry" else "$n bank entries"}" else null)
  }
  Card(variant = CardVariant.Brass, gap = 4.dp) {
    Text(if (missed.size == 1) "Did this ${name.lowercase()} come?" else "Did these ${missed.size} ${name.lowercase()} payments come?", variant = Variant.Heading)
    Text("Tap one to add it. If its bank entry is here already, the two are linked.", variant = Variant.Small)
    for (day in missed.takeLast(4).reversed()) Row(
      Modifier.fillMaxWidth().pressable(0.985f, "light", label = "Add ${money(income.amount, true)} of ${dateLabel(day)}") { add(listOf(day)) }.padding(vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
      Icon("plus", 18, theme.brassFg, 2.2f)
      Text(dateLabel(day), Modifier.weight(1f), weight = 500)
      Text(money(income.amount, true), weight = 500, tabular = true)
    }
    if (missed.size > 4) Text("and ${missed.size - 4} earlier", variant = Variant.Caption)
    Row(Modifier.padding(top = 6.dp), Arrangement.spacedBy(10.dp)) {
      // "No" starts asking from the next one.
      Button(if (missed.size == 1) "No" else "None of them", {
        val from = now + 86_400_000L
        App.scope.launch { save(App.db, inv.copy(details = parseDetails(inv).apply { this.income = income.copy(next = nextDue(income, from) ?: from) }.toString())) }
      }, Modifier.weight(1f), ButtonVariant.Secondary, ButtonSize.Sm)
      if (missed.size > 1) Button("Add all ${missed.size}", { add(missed) }, Modifier.weight(1f), size = ButtonSize.Sm)
    }
  }
}

/** Entries shown before "Show all": a monthly SIP has hundreds. */
private const val RECENT = 6

/** Every entry by year, newest first; tap one to change it. */
@Composable
private fun History(inv: Investment, list: List<InvestmentEntry>, unitShort: String, accountName: (String?) -> String?, onOpen: (InvestmentEntry) -> Unit) {
  var all by rememberSaveable { mutableStateOf(false) }
  SectionTitle("Entries", Modifier.padding(top = 10.dp), detail = if (list.isEmpty()) null else "${list.size}")
  if (list.isEmpty()) {
    Panel { Text("Nothing recorded yet. Add what you put in, and the rest is worked out from it.", variant = Variant.Small) }
    return
  }
  val newest = list.sortedByDescending { it.date }
  val shown = if (all || list.size <= RECENT + 2) newest else newest.take(RECENT)
  fun yearOf(e: InvestmentEntry) = calendarOf(e.date).get(java.util.Calendar.YEAR)
  // A yearly premium is one entry a year: headings would only repeat it.
  val byYear = newest.groupingBy(::yearOf).eachCount().values.any { it > 1 }
  Panel {
    for ((year, group) in if (byYear) shown.groupBy(::yearOf) else mapOf(0 to shown)) {
      // The year's total, over all its entries and not just the ones on screen.
      val putIn = newest.filter { it.kind in MONEY_IN && yearOf(it) == year }.sumOf { it.amount }
      if (byYear) Row(Modifier.fillMaxWidth().padding(top = if (year == yearOf(shown[0])) 0.dp else 14.dp, bottom = 2.dp)) {
        Text("$year", Modifier.weight(1f).semantics { heading() }, Variant.Small, weight = 600, tone = Tone.Default)
        if (putIn > 0) Text("${money(putIn)} put in", variant = Variant.Caption, tabular = true)
      }
      group.forEachIndexed { i, e ->
        if (i > 0) Divider()
        val quiet = e.kind == "valuation" || e.kind in UNIT_KINDS
        val (icon, tint) = when (e.kind) {
          in MONEY_IN -> "ms:savings" to theme.primary
          "valuation" -> "ms:edit_note" to theme.fgMuted
          "bonus" -> "ms:redeem" to theme.fgMuted
          "split" -> "ms:call_split" to theme.fgMuted
          "charge" -> "ms:content_cut" to theme.fgMuted
          else -> "ms:payments" to theme.success
        }
        ListRow(
          kindLabel(inv.type, e.kind), icon = icon, iconColor = tint,
          subtitle = listOfNotNull(
            if (byYear) dayMonth(e.date, false) else dateLabel(e.date), e.units?.takeIf { it > 0 && e.kind !in UNIT_KINDS }?.let { "${fix4(it)} $unitShort" }, accountName(e.accountId), e.note?.ifEmpty { null },
          ).joinToString(" · "),
          right = when (e.kind) {
            "bonus" -> "+${fix4(e.units ?: 0.0)} free"
            "split" -> "1 became ${fix4(e.units ?: 1.0)}"
            "charge" -> "−${fix4(e.units ?: 0.0)} units"
            else -> (if (quiet || e.kind in MONEY_IN) "" else "+") + money(e.amount, e.amount % 1 != 0.0)
          },
          rightColor = if (quiet) theme.fgMuted else if (e.kind in MONEY_IN) theme.fg else theme.success, onPress = { onOpen(e) },
        )
      }
    }
    if (shown.size < list.size) Button("Show all ${list.size}", { all = true }, Modifier.padding(top = 6.dp), ButtonVariant.Link, ButtonSize.Sm, fullWidth = true)
  }
}
