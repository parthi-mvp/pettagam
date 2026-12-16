package com.pettagam.app.screens

import com.pettagam.app.components.SplitBar
import com.pettagam.app.ui.Headline
import com.pettagam.app.ui.Reading
import com.pettagam.app.ui.TextTabs
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pettagam.app.App
import com.pettagam.app.ai.aiMonthSummary
import com.pettagam.app.ai.aiTaxCheck
import com.pettagam.app.ai.financialYear
import com.pettagam.app.budget.budgetOverview
import com.pettagam.app.components.AiNote
import com.pettagam.app.components.BUDGET_TEXT
import com.pettagam.app.components.BudgetBar
import com.pettagam.app.components.CashFlowBars
import com.pettagam.app.components.CategoryTrendList
import com.pettagam.app.components.DayTotal
import com.pettagam.app.components.Icon
import com.pettagam.app.components.MonthFlow
import com.pettagam.app.components.PaceChart
import com.pettagam.app.components.RankedShareItem
import com.pettagam.app.components.RankedShares
import com.pettagam.app.components.SpendCalendar
import com.pettagam.app.components.TxnList
import com.pettagam.app.components.categoryIcon
import com.pettagam.app.db.emitChange
import com.pettagam.app.db.listTransactions
import com.pettagam.app.db.tagTotals
import com.pettagam.app.db.useLiveQuery
import com.pettagam.app.lib.MONTHS_SHORT
import com.pettagam.app.lib.calendarOf
import com.pettagam.app.lib.dayMonth
import com.pettagam.app.lib.localTime
import com.pettagam.app.lib.money
import com.pettagam.app.lib.monthRange
import com.pettagam.app.nav.Params
import com.pettagam.app.nav.StackOptions
import com.pettagam.app.nav.router
import com.pettagam.app.reminders.clearRecurringHidden
import com.pettagam.app.reminders.hiddenRecurring
import com.pettagam.app.reminders.setRecurringHidden
import com.pettagam.app.reminders.visibleRecurring
import com.pettagam.app.reports.Recurring
import com.pettagam.app.reports.cardStatements
import com.pettagam.app.reports.categoryBreakdown
import com.pettagam.app.reports.categoryTrend
import com.pettagam.app.reports.dailySpend
import com.pettagam.app.reports.insights
import com.pettagam.app.reports.monthlyTrend
import com.pettagam.app.reports.netWorth
import com.pettagam.app.reports.paymentMethods
import com.pettagam.app.reports.spendPace
import com.pettagam.app.reports.topMerchants
import com.pettagam.app.sms.viaLabel
import com.pettagam.app.theme.SERIES_COLORS
import com.pettagam.app.theme.hex
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Amount
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.Card
import com.pettagam.app.ui.Choice
import com.pettagam.app.ui.DialogButton
import com.pettagam.app.ui.Divider
import com.pettagam.app.ui.Empty
import com.pettagam.app.ui.IconTile
import com.pettagam.app.ui.ListRow
import com.pettagam.app.ui.MonthSwitcher
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.SectionTitle
import com.pettagam.app.ui.ShareBar
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.dialog
import com.pettagam.app.ui.pressable
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import com.pettagam.app.components.CategoryTrend as TrendItem

private fun pctOf(part: Double, whole: Double) = if (whole != 0.0) "${Math.round(part / whole * 100)}%" else "0%"
private val TABS = listOf(Choice("overview", "Overview"), Choice("spending", "Spending"), Choice("bills", "Bills"), Choice("wealth", "Wealth"))

private fun sameDay(a: Long, b: Long): Boolean {
  val x = calendarOf(a)
  val y = calendarOf(b)
  return x.get(Calendar.YEAR) == y.get(Calendar.YEAR) && x.get(Calendar.DAY_OF_YEAR) == y.get(Calendar.DAY_OF_YEAR)
}

/** "3 – 9 Oct", or one date when it's a single day. */
private fun spanLabel(first: Long, last: Long): String {
  fun f(t: Long, month: Boolean) = if (month) dayMonth(t, false) else calendarOf(t).get(Calendar.DAY_OF_MONTH).toString()
  if (sameDay(first, last)) return f(last, true)
  val a = calendarOf(first)
  val b = calendarOf(last)
  val sameMonth = a.get(Calendar.MONTH) == b.get(Calendar.MONTH) && a.get(Calendar.YEAR) == b.get(Calendar.YEAR)
  return "${f(first, !sameMonth)} – ${f(last, true)}"
}

/** "03 Oct" (en-IN `day: '2-digit', month: 'short'`). */
private fun day2(t: Long) = calendarOf(t).let { "${it.get(Calendar.DAY_OF_MONTH).toString().padStart(2, '0')} ${MONTHS_SHORT[it.get(Calendar.MONTH)]}" }

private val CADENCE_LABEL = mapOf("weekly" to "Weekly", "monthly" to "Monthly", "quarterly" to "Every 3 months", "yearly" to "Yearly")

/** A card with its own padding (`rounded-2xl px-3.5 py-3.5`, `… py-1`). */
@Composable
private fun PadCard(vertical: Dp = 14.dp, gap: Dp = 8.dp, content: @Composable ColumnScope.() -> Unit) = Card(padded = false) {
  Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = vertical), Arrangement.spacedBy(gap), content = content)
}

/** One titled block: the title sits outside its card, like Home. */
@Composable
private fun Block(title: String, action: String? = null, onAction: () -> Unit = {}, detail: String? = null, content: @Composable ColumnScope.() -> Unit) {
  Column(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.spacedBy(8.dp)) {
    SectionTitle(title, action = action, onAction = onAction, detail = detail)
    content()
  }
}

/** Top border line, then the content (`border-t border-line pt-3`). */
@Composable
private fun TopRule(pad: Dp, content: @Composable () -> Unit) = Column {
  Divider()
  Box(Modifier.padding(top = pad)) { content() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReportsScreen(p: Params) {
  var offset by rememberSaveable { mutableIntStateOf(0) }
  val today = remember { System.currentTimeMillis() }
  var tab by rememberSaveable { mutableStateOf(p["tab"]?.takeIf { t -> TABS.any { it.value == t } } ?: "overview") }
  var day by rememberSaveable { mutableStateOf<Int?>(null) }
  fun changeMonth(o: Int) {
    day = null
    offset = o
  }
  val range = monthRange(offset)
  val start = range.start
  val end = range.end
  val sc = calendarOf(start)
  val sy = sc.get(Calendar.YEAR)
  val sm = sc.get(Calendar.MONTH)
  // A past month is read as of its last day, so its pace line runs the whole month.
  val asOf = if (offset == 0) System.currentTimeMillis() else localTime(sy, sm + 1, 0)
  val tables = listOf("transactions", "categories")
  val cats = useLiveQuery(tables, start) { d -> categoryBreakdown(d, start, end) }.data
  val incomeCats = useLiveQuery(tables, start) { d -> categoryBreakdown(d, start, end, "income") }.data
  val pace = useLiveQuery(listOf("transactions"), start) { d -> spendPace(d, asOf) }.data
  val budget = useLiveQuery(listOf("budgets", "transactions", "categories"), start) { d -> budgetOverview(d, start, end) }.data
  val merchants = useLiveQuery(listOf("transactions"), start) { d -> topMerchants(d, start, end) }.data
  val methods = useLiveQuery(listOf("transactions"), start) { d -> paymentMethods(d, start, end) }.data
  val trend = useLiveQuery(listOf("transactions")) { d -> monthlyTrend(d, 6) }.data
  val catTrend = useLiveQuery(tables, start) { d -> categoryTrend(d, 6, asOf) }.data
  val incomeTrend = useLiveQuery(tables, start) { d -> categoryTrend(d, 6, asOf, "income") }.data
  val tags = useLiveQuery(listOf("transactions")) { d -> tagTotals(d) }.data
  val daily = useLiveQuery(listOf("transactions"), start) { d -> dailySpend(d, start, end) }.data
  val dayStart = day?.let { localTime(sy, sm, it + 1) }
  val dayRows = useLiveQuery(listOf("transactions", "accounts", "categories"), dayStart) { d ->
    if (dayStart == null) emptyList() else listTransactions(d, from = dayStart, to = dayStart + 86_400_000)
  }.data
  val cardsDue = useLiveQuery(listOf("transactions", "accounts", "categories")) { d -> cardStatements(d) }.data
  val recurring = useLiveQuery(tables) { d -> visibleRecurring(d) }.data
  val hidden = useLiveQuery(listOf("transactions")) { d -> hiddenRecurring(d) }.data
  // Hidden merchants live in local settings; nudge the queries that read them.
  fun hide(merchant: String) = App.scope.launch { setRecurringHidden(App.db, merchant, true); emitChange("transactions") }
  fun reviewRecurring(r: Recurring) = dialog(
    r.merchant,
    "About ${money(r.monthly * 12)} a year. Last charged ${dayMonth(r.last, false)}. Not using it? Cancel it with ${r.merchant}; Pettagam only tracks it.",
    listOf(DialogButton("Close", "cancel"), DialogButton("Not a subscription") { hide(r.merchant) }),
  )
  val nw = useLiveQuery(listOf("accounts", "transactions", "investments", "investment_entries")) { d -> netWorth(d) }.data
  val tips = useLiveQuery(listOf("transactions", "accounts", "investments")) { d -> insights(d) }.data
  val brass = theme.brass
  val danger = theme.danger
  val muted = theme.fgMuted

  val spent = cats?.sumOf { it.total } ?: 0.0
  val earned = incomeCats?.sumOf { it.total } ?: 0.0
  val saved = earned - spent
  val monthShort = MONTHS_SHORT[sm]
  // Against last month: by the same day for the running month, whole months otherwise.
  val prevRef = if (pace != null) pace.previous.getOrNull(minOf(pace.today, pace.previous.size - 1)) ?: 0.0 else 0.0
  val diff = spent - prevRef
  val shares = (cats ?: emptyList()).filter { it.total > 0 }.map { RankedShareItem(it.id ?: it.name, it.name, it.color, categoryIcon(it.name, null, it.icon), it.total) }
  val maxAlloc = nw?.allocation?.firstOrNull()?.value ?: 0.0
  val trendItems = (catTrend ?: emptyList()).filter { c -> c.months.any { it > 0 } }.take(6)
    .map { TrendItem(it.id ?: "none", it.name, it.color, categoryIcon(it.name, null, it.icon), it.months) }
  val incomeItems = (incomeTrend ?: emptyList()).filter { c -> c.months.any { it > 0 } }.take(5)
    .map { TrendItem(it.id ?: "none", it.name, it.color, categoryIcon(it.name, null, it.icon), it.months) }
  val topTags = (tags ?: emptyList()).filter { it.spent > 0 }.sortedByDescending { it.spent }.take(6)
  val year = sy
  val recurringMonthly = (recurring ?: emptyList()).sumOf { it.monthly }

  Screen {
    StackOptions(headerRight = { Button("Export", { router.push("/export") }, size = ButtonSize.Sm, variant = ButtonVariant.Tinted) })

    TextTabs(TABS, tab, { tab = it }, Modifier.fillMaxWidth())
    // Only Overview and Spending are read by month; bills and wealth are as of today.
    if (tab == "overview" || tab == "spending") MonthSwitcher(offset) { changeMonth(it) }

    if (tab == "overview") {
      // The month at a glance: what went out, against last month, then in and kept.
      Column(Modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.spacedBy(14.dp)) {
        Headline(
          "Spent", money(spent), if (pace != null && prevRef > 0) "${if (diff > 0) "+" else "−"}${money(kotlin.math.abs(diff))}" else null, diff <= 0,
          if (pace != null && prevRef > 0) "against ${pace.previousLabel}${if (offset == 0) " by today" else ""}" else null,
        )
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
          Reading("Money in", money(earned), Modifier.weight(1f))
          Reading(if (saved >= 0) "Kept" else "Short by", money(kotlin.math.abs(saved)), Modifier.weight(1f), if (saved < 0) danger else null)
          Reading("Savings rate", if (earned > 0) pctOf(maxOf(0.0, saved), earned) else "—", Modifier.weight(1f))
        }
        if (pace != null && (spent > 0 || prevRef > 0)) PadCard { PaceChart(pace.current, pace.previous, pace.days, budget?.overall?.budget?.amount, monthShort, pace.previousLabel) }
      }

      key(start) { AiNote("Summarise this month with AI") { aiMonthSummary(App.db, offset) } }

      if (trend != null && trend.any { it.income > 0 || it.expense > 0 }) {
        Block("Cash flow", detail = "Last 6 months") {
          PadCard { CashFlowBars(trend.map { MonthFlow(it.label, it.income, it.expense) }) }
        }
      }

      // Where the money comes from, each source against its usual.
      if (incomeItems.isNotEmpty()) {
        Block("Income sources", detail = "Last 6 months") {
          PadCard { CategoryTrendList(incomeItems, upIsGood = true) }
        }
      }

      if (!tips.isNullOrEmpty()) {
        Block("Insights") {
          PadCard(gap = 12.dp) {
            for (tip in tips) {
              Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon("bulb", 18, brass, 2f)
                Text(tip, Modifier.weight(1f), tone = Tone.Default)
              }
            }
          }
        }
      }

      // The whole year: its own page.
      Box(Modifier.padding(top = 12.dp).pressable(0.98f) { router.push("/year", "year" to year.toString()) }) {
        PadCard {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconTile("ms:calendar_month", color = brass, size = 36)
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
              Text("$year in review", tone = Tone.Default, weight = 500)
              Text("Totals, best and worst months, top categories", variant = Variant.Caption)
            }
            Icon("chevronRight", 18, muted)
          }
        }
      }
    }

    if (tab == "spending") {
      // Each day of the month, shaded by spend; tap one for its entries.
      if (daily != null && pace != null && daily.any { it.total > 0 }) {
        Block("Daily spending", detail = "${money(spent / (pace.today + 1))} a day on average") {
          PadCard(gap = 12.dp) {
            SpendCalendar(start, daily.map { DayTotal(it.total, it.count) }, pace.today, day, { day = it })
            val dd = day
            if (dd != null && dayStart != null) {
              TopRule(12.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                  Text(SimpleDateFormat("EEEE, d MMMM", Locale.ENGLISH).format(Date(dayStart)), tone = Tone.Default, weight = 500)
                  val ds = daily.getOrNull(dd)
                  Text(
                    if (ds != null && ds.total > 0) "${money(ds.total)} spent · ${ds.count} ${if (ds.count == 1) "entry" else "entries"}" else "Nothing spent",
                    variant = Variant.Small, tabular = true,
                  )
                }
              }
            } else {
              Text("Tap a day to see its entries", variant = Variant.Caption)
            }
          }
          if (day != null && !dayRows.isNullOrEmpty()) TxnList(dayRows)
        }
      }

      // Where it went: every category, ranked.
      Block("Where it went", detail = if (shares.isNotEmpty()) "${shares.size} categories" else null) {
        if (cats != null && shares.isEmpty()) Empty("No spending recorded this month.", art = "chart")
        else PadCard { RankedShares(shares, spent) }
      }

      // Each category against its own usual: what's creeping up.
      if (trendItems.isNotEmpty()) {
        Block("Category trends", detail = "Last 6 months") {
          PadCard { CategoryTrendList(trendItems) }
        }
      }

      // Budget vs actual for the selected month.
      if (budget != null && (budget.overall != null || budget.categories.isNotEmpty())) {
        Block("Budgets", action = "Edit", onAction = { router.push("/budgets") }) {
          PadCard(gap = 14.dp) {
            val rows = listOfNotNull(budget.overall?.let { Triple("all", "All spending", it.status) }) +
              budget.categories.map { Triple(it.budget.id, it.category?.name ?: "", it.status) }
            for ((_, name, s) in rows) {
              Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                  Text(name, Modifier.weight(1f, fill = false).padding(end = 8.dp).alignByBaseline(), tone = Tone.Default, maxLines = 1)
                  Text(
                    "${money(s.spent)} of ${money(s.limit)}", Modifier.alignByBaseline(), Variant.Small,
                    tone = if (s.state == "ok") Tone.Muted else BUDGET_TEXT[s.state], tabular = true,
                  )
                }
                BudgetBar(used = s.used, state = s.state, thin = true)
              }
            }
          }
        }
      }

      // How the month's spending was paid; only once some entries say so.
      if (methods != null && methods.any { it.via != null }) {
        Block("How you paid") {
          PadCard(gap = 12.dp) {
            methods.forEachIndexed { i, m ->
              ShareBar(
                viaLabel(m.via) ?: "Not recorded", m.total, methods[0].total,
                hex(if (m.via != null) SERIES_COLORS[i % SERIES_COLORS.size] else "#8E8E93"),
                "${money(m.total)} · ${pctOf(m.total, spent)}",
              )
            }
          }
        }
      }

      if (!merchants.isNullOrEmpty()) {
        Block("Top merchants") {
          PadCard(vertical = 4.dp, gap = 0.dp) {
            merchants.forEachIndexed { i, m ->
              if (i > 0) Divider()
              ListRow(m.merchant, icon = "bag", subtitle = "${m.count} payment${if (m.count > 1) "s" else ""}", right = money(m.total))
            }
          }
        }
      }

      // Trips, events, projects: spending across categories, by tag.
      if (topTags.isNotEmpty()) {
        Block("By tag", action = "All tags", onAction = { router.push("/tags") }) {
          PadCard(gap = 14.dp) {
            for (t in topTags) {
              Column(
                Modifier.fillMaxWidth().pressable(0.99f, label = "${t.tag}: ${money(t.spent)}, ${t.count} entries") { router.push("/tag", "name" to t.tag) },
                Arrangement.spacedBy(6.dp),
              ) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                  Text("#${t.tag}", Modifier.weight(1f).alignByBaseline(), tone = Tone.Default, maxLines = 1)
                  Text(money(t.spent), Modifier.alignByBaseline(), weight = 500, tone = Tone.Default, tabular = true)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                  Box(Modifier.weight(1f).height(6.dp).clip(CircleShape).background(theme.fill)) {
                    Box(Modifier.fillMaxWidth((t.spent / topTags[0].spent).toFloat().coerceIn(0f, 1f)).fillMaxHeight().background(theme.primary, CircleShape))
                  }
                  Text("${t.count} ${if (t.count == 1) "entry" else "entries"} · ${spanLabel(t.first, t.last)}", variant = Variant.Caption, tabular = true)
                }
              }
            }
          }
        }
      }
    }

    if (tab == "bills") {
      if (cardsDue?.isEmpty() == true && recurring?.isEmpty() == true) Empty("No credit cards or recurring payments yet.", art = "calendar")
      // Credit cards by billing cycle, not calendar month: what the next statement will hold.
      if (!cardsDue.isNullOrEmpty()) {
        Block("Card statements", action = "Accounts", onAction = { router.push("/accounts") }) {
          for (c in cardsDue) {
            val name = "${c.name}${if (!c.last4.isNullOrEmpty()) " ••${c.last4}" else ""}"
            val open = c.open
            if (open == null) {
              PadCard(vertical = 4.dp, gap = 0.dp) {
                ListRow(name, icon = "card", subtitle = "Add its statement day to see each billing cycle", onPress = { router.push("/account-form", "id" to c.id) })
              }
              continue
            }
            fun fmt(t: Long) = dayMonth(t, false)
            fun lastDayOf(e: Long) = e - 86_400_000
            PadCard(gap = 12.dp) {
              Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                Text(name, Modifier.weight(1f).alignByBaseline(), tone = Tone.Default, weight = 500, maxLines = 1)
                Text("Statement ${fmt(open.statement)}", Modifier.alignByBaseline(), Variant.Caption)
              }
              Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Amount(money(open.total), size = 22, weight = 600)
                Text(
                  "${fmt(open.start)} – ${fmt(lastDayOf(open.end))} · ${open.count} ${if (open.count == 1) "entry" else "entries"} so far",
                  variant = Variant.Small, tabular = true,
                )
              }
              val limit = c.limit
              if (limit != null && limit != 0.0) {
                BudgetBar(
                  used = open.total / limit,
                  state = if (open.total > limit * 0.9) "over" else if (open.total > limit * 0.7) "near" else "ok",
                  thin = true,
                )
              }
              if (open.top.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  for (t in open.top) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                      Box(Modifier.size(8.dp).background(hex(t.color), CircleShape))
                      Text(t.name, variant = Variant.Caption, tone = Tone.Default)
                      Text(money(t.total), variant = Variant.Caption, tabular = true)
                    }
                  }
                }
              }
              val last = c.last
              if (last != null) {
                TopRule(10.dp) {
                  Text("Last statement ${money(last.total)} · ${fmt(last.start)} – ${fmt(lastDayOf(last.end))}", variant = Variant.Caption, tabular = true)
                }
              }
            }
          }
        }
      }

      // Subscriptions, rent, EMIs, bills: found from steady payments, not entered by hand.
      if (!recurring.isNullOrEmpty()) {
        Block("Recurring", detail = "${money(recurringMonthly)} a month · ${money(recurringMonthly * 12)} a year") {
          PadCard(vertical = 4.dp, gap = 0.dp) {
            recurring.forEachIndexed { i, r ->
              if (i > 0) Divider()
              val rise = r.rise
              Row(
                Modifier.fillMaxWidth().pressable(0.98f) { reviewRecurring(r) }.padding(vertical = 12.dp),
                Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
              ) {
                IconTile(categoryIcon(r.category ?: "", null, r.icon), color = hex(r.color ?: "#8E8E93"), size = 32)
                Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                  Text(r.merchant, tone = Tone.Default, maxLines = 1)
                  Text("${CADENCE_LABEL[r.cadence]} · ${if (r.next < today) "due now" else "next ${day2(r.next)}"}", variant = Variant.Caption, maxLines = 1)
                  if (rise != null && rise != 0.0) {
                    Text("Price went up ${money(rise)} on the last charge", variant = Variant.Caption, tone = Tone.Warning, tabular = true, maxLines = 1)
                  }
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                  Amount(money(if (rise != null && rise != 0.0) r.latest else r.amount), size = 15)
                  if (r.cadence != "monthly") Text("${money(r.monthly)}/mo", variant = Variant.Caption, tabular = true)
                }
              }
            }
          }
        }
      }
      if (!hidden.isNullOrEmpty()) {
        Button(
          "${hidden.size} marked “not a subscription” · show again",
          { App.scope.launch { clearRecurringHidden(App.db); emitChange("transactions") } },
          size = ButtonSize.Sm, variant = ButtonVariant.Link, fullWidth = true,
        )
      }
    }

    if (tab == "wealth") {
      if (nw != null) {
        val owe = nw.creditCardDue + nw.loans + nw.chitDues
        Column(Modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.spacedBy(14.dp)) {
          Headline("Net worth", if (nw.net < 0) "−${money(-nw.net)}" else money(nw.net), null, true, null)
          SplitBar(listOf(nw.bank to theme.primary, nw.investments to brass, owe to danger))
          PadCard(vertical = 4.dp, gap = 0.dp) {
            ListRow("Bank, cash & wallets", icon = "bank", right = money(nw.bank), onPress = { router.push("/accounts") })
            Divider()
            ListRow("Investments", icon = "trend", right = money(nw.investments), onPress = { router.push("/investments") })
            Divider()
            ListRow(
              "Card dues", icon = "card", right = if (nw.creditCardDue > 0) "−${money(nw.creditCardDue)}" else money(0.0),
              rightColor = if (nw.creditCardDue > 0) danger else null,
            )
            Divider()
            ListRow("Loans", icon = "receipt", right = if (nw.loans > 0) "−${money(nw.loans)}" else money(0.0), rightColor = if (nw.loans > 0) danger else null)
            if (nw.chitDues > 0) {
              Divider()
              ListRow("Chit installments still owed", icon = "chit", right = "−${money(nw.chitDues)}", rightColor = danger)
            }
          }
        }
      }

      if (nw != null && nw.allocation.isNotEmpty()) {
        Block("Investments", action = "Open", onAction = { router.push("/investments") }) {
          PadCard(gap = 12.dp) {
            nw.allocation.forEachIndexed { i, a ->
              ShareBar(a.label, a.value, maxAlloc, hex(SERIES_COLORS[i % SERIES_COLORS.size]), "${money(a.value)} · ${pctOf(a.value, nw.investments)}")
            }
          }
        }
      }

      AiNote("Tax-saving check (80C) for ${financialYear().label}") { aiTaxCheck(App.db) }
    }
  }
}
