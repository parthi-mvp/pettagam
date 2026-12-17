package com.pettagam.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pettagam.app.components.CashFlowBars
import com.pettagam.app.components.Icon
import com.pettagam.app.components.MonthFlow
import com.pettagam.app.components.RankedShareItem
import com.pettagam.app.components.RankedShares
import com.pettagam.app.components.categoryIcon
import com.pettagam.app.db.useLiveQuery
import com.pettagam.app.lib.calendarOf
import com.pettagam.app.lib.dayMonth
import com.pettagam.app.lib.haptic
import com.pettagam.app.lib.localTime
import com.pettagam.app.lib.money
import com.pettagam.app.lib.monthLabel
import com.pettagam.app.nav.Params
import com.pettagam.app.nav.router
import com.pettagam.app.reports.biggestExpense
import com.pettagam.app.reports.categoryBreakdown
import com.pettagam.app.reports.monthlyTrend
import com.pettagam.app.reports.topMerchants
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Amount
import com.pettagam.app.ui.Card
import com.pettagam.app.ui.Choice
import com.pettagam.app.ui.Divider
import com.pettagam.app.ui.Empty
import com.pettagam.app.ui.ListRow
import com.pettagam.app.ui.RadiusChip
import com.pettagam.app.ui.RadiusInput
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.SectionTitle
import com.pettagam.app.ui.SegmentedControl
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.pressable
import com.pettagam.app.ui.shadowCard
import java.util.Calendar
import kotlin.math.abs

private val KINDS = listOf(Choice("calendar", "Calendar year"), Choice("fy", "Financial year"))

private data class YearPeriod(val start: Long, val end: Long, val lastMonth: Long, val label: String)

/** Jan–Dec, or Apr–Mar (the Indian financial year), starting in `year`. */
private fun period(kind: String, year: Int): YearPeriod {
  val m = if (kind == "fy") 3 else 0
  return YearPeriod(
    start = localTime(year, m, 1),
    end = localTime(year + 1, m, 1),
    lastMonth = localTime(year + 1, m - 1, 1),
    label = if (kind == "fy") "FY $year-${(year + 1).toString().substring(2)}" else year.toString(),
  )
}

/** A card with its own padding (`rounded-2xl px-3.5 py-3.5`, `… py-1`). */
@Composable
private fun PadCard(vertical: Dp = 14.dp, gap: Dp = 8.dp, content: @Composable () -> Unit) = Card(padded = false) {
  Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = vertical), Arrangement.spacedBy(gap)) { content() }
}

@Composable
fun YearScreen(p: Params) {
  val now = remember { System.currentTimeMillis() }
  val nowCal = remember { calendarOf(now) }
  var kind by rememberSaveable { mutableStateOf("calendar") }
  fun thisYear(k: String) = if (k == "fy" && nowCal.get(Calendar.MONTH) < 3) nowCal.get(Calendar.YEAR) - 1 else nowCal.get(Calendar.YEAR)
  var year by rememberSaveable { mutableIntStateOf(p["year"]?.toIntOrNull()?.takeIf { it != 0 } ?: thisYear("calendar")) }
  val per = period(kind, year)
  val prev = period(kind, year - 1)

  val months = useLiveQuery(listOf("transactions"), per.start) { d -> monthlyTrend(d, 12, per.lastMonth) }.data
  // A year still running is compared with the same part of the last one.
  val running = now in per.start until per.end
  val prevEnd = if (running) calendarOf(now).apply { add(Calendar.YEAR, -1) }.timeInMillis else prev.end
  val lastYear = useLiveQuery(listOf("transactions", "categories"), per.start) { d -> categoryBreakdown(d, prev.start, prevEnd) }.data
  val cats = useLiveQuery(listOf("transactions", "categories"), per.start) { d -> categoryBreakdown(d, per.start, per.end) }.data
  val merchants = useLiveQuery(listOf("transactions"), per.start) { d -> topMerchants(d, per.start, per.end, 5) }.data
  val biggest = useLiveQuery(listOf("transactions", "categories"), per.start) { d -> biggestExpense(d, per.start, per.end) }.data

  val spent = (months ?: emptyList()).sumOf { it.expense }
  val earned = (months ?: emptyList()).sumOf { it.income }
  val kept = earned - spent
  val prevSpent = (lastYear ?: emptyList()).sumOf { it.total }
  // Best and worst among months that have happened and have spending.
  val past = (months ?: emptyList()).filter { it.start <= now && it.expense > 0 }
  val heaviest = past.reduceOrNull { a, b -> if (b.expense > a.expense) b else a }
  val lightest = if (past.size > 1) past.reduce { a, b -> if (b.expense < a.expense) b else a } else null
  val bestKept = past.reduceOrNull { a, b -> if (b.income - b.expense > a.income - a.expense) b else a }
  val total = (cats ?: emptyList()).sumOf { it.total }
  val top = (cats ?: emptyList()).filter { it.total > 0 }
  val shares = top.take(6).map { RankedShareItem(it.id ?: it.name, it.name, it.color, categoryIcon(it.name, null, it.icon), it.total) } +
    (if (top.size > 6) listOf(RankedShareItem("other", "Other", "#8E8E93", "ms:category", top.drop(6).sumOf { it.total })) else emptyList())
  val canNext = period(kind, year + 1).start <= now

  fun step(d: Int) {
    haptic.selection()
    year += d
  }

  @Composable
  fun arrow(icon: String, label: String, enabled: Boolean, d: Int) = Box(
    Modifier.pressable(0.92f, label = label, enabled = enabled) { step(d) }.alpha(if (enabled) 1f else 0.4f)
      .shadowCard(RadiusChip).clip(RadiusChip).background(if (theme.dark) theme.raised else theme.surface).size(36.dp),
    Alignment.Center,
  ) { Icon(icon, 18, if (enabled) theme.fg else theme.fgSubtle, 2.2f) }

  Screen {
    SegmentedControl(KINDS, kind, { k ->
      kind = k
      year = thisYear(k)
    })
    Row(Modifier.fillMaxWidth().height(44.dp).background(theme.fill, RadiusInput).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
      arrow("chevronLeft", "Previous year", true, -1)
      Box(Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, Alignment.Center) {
        Text(per.label, weight = 600, tone = Tone.Default)
      }
      arrow("chevronRight", "Next year", canNext, 1)
    }

    if (months != null && spent == 0.0 && earned == 0.0) {
      Empty("Nothing recorded in ${per.label}.", art = "chart")
    } else {
      // The year in four numbers.
      PadCard(gap = 14.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text("Spent", variant = Variant.Small)
          Amount(money(spent), size = 28, weight = 600, letterSpacing = -0.4)
          if (prevSpent > 0) {
            Text(
              "${Math.round(abs(spent - prevSpent) / prevSpent * 100)}% ${if (spent > prevSpent) "more" else "less"} than ${if (running) "by this day in " else ""}${prev.label}",
              variant = Variant.Small, tone = if (spent > prevSpent) Tone.Danger else Tone.Success, tabular = true,
            )
          }
        }
        Column {
          Divider()
          Row(Modifier.padding(top = 12.dp)) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
              Text("Money in", variant = Variant.Caption)
              Amount(money(earned), size = 16)
            }
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
              Text(if (kept >= 0) "Kept" else "Short by", variant = Variant.Caption)
              Amount(money(abs(kept)), size = 16, color = if (kept < 0) theme.danger else null)
            }
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
              Text("Savings rate", variant = Variant.Caption)
              Amount(if (earned > 0) "${Math.round(maxOf(0.0, kept) / earned * 100)}%" else "—", size = 16)
            }
          }
        }
      }

      if (months != null) {
        Column(Modifier.padding(top = 12.dp), Arrangement.spacedBy(8.dp)) {
          SectionTitle("Month by month")
          PadCard { CashFlowBars(months.map { MonthFlow(it.label, it.income, it.expense) }) }
        }
      }

      if (heaviest != null) {
        Column(Modifier.padding(top = 12.dp), Arrangement.spacedBy(8.dp)) {
          SectionTitle("Highlights")
          PadCard(vertical = 4.dp, gap = 0.dp) {
            ListRow("Heaviest month", icon = "trend", subtitle = monthLabel(heaviest.start), right = money(heaviest.expense))
            if (lightest != null) {
              Divider()
              ListRow("Lightest month", icon = "ms:eco", subtitle = monthLabel(lightest.start), right = money(lightest.expense))
            }
            if (bestKept != null && bestKept.income > bestKept.expense) {
              Divider()
              ListRow("Kept the most", icon = "ms:savings", subtitle = monthLabel(bestKept.start), right = money(bestKept.income - bestKept.expense))
            }
            if (biggest != null) {
              Divider()
              ListRow(
                "Biggest single expense", icon = "receipt",
                subtitle = "${biggest.merchant ?: biggest.note ?: biggest.category ?: "Expense"} · ${dayMonth(biggest.date, false)}",
                right = money(biggest.amount),
                onPress = { router.push("/transaction-form", "id" to biggest.id) },
              )
            }
          }
        }
      }

      if (shares.isNotEmpty()) {
        Column(Modifier.padding(top = 12.dp), Arrangement.spacedBy(8.dp)) {
          SectionTitle("Where it went")
          PadCard { RankedShares(shares, total) }
        }
      }

      if (!merchants.isNullOrEmpty()) {
        Column(Modifier.padding(top = 12.dp), Arrangement.spacedBy(8.dp)) {
          SectionTitle("Top merchants")
          PadCard(vertical = 4.dp, gap = 0.dp) {
            merchants.forEachIndexed { i, m ->
              if (i > 0) Divider()
              ListRow(m.merchant, icon = "bag", subtitle = "${m.count} payment${if (m.count > 1) "s" else ""}", right = money(m.total))
            }
          }
        }
      }
    }
  }
}
