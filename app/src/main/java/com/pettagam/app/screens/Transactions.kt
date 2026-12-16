package com.pettagam.app.screens

import com.pettagam.app.ui.TabPage
import com.pettagam.app.components.DayHead
import com.pettagam.app.ui.TextTabs
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.heading
import com.pettagam.app.components.PulseStrip
import com.pettagam.app.components.TxnRowItem
import com.pettagam.app.components.daysOf
import com.pettagam.app.lib.calendarOf
import com.pettagam.app.lib.dayMonth
import com.pettagam.app.theme.FontFigures
import com.pettagam.app.ui.RadiusInput
import com.pettagam.app.ui.Reading
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.pressable
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.pettagam.app.components.Icon
import com.pettagam.app.db.listTransactions
import com.pettagam.app.db.useLiveQuery
import com.pettagam.app.lib.money
import com.pettagam.app.lib.monthRange
import com.pettagam.app.nav.router
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.ui.Choice
import com.pettagam.app.ui.Empty
import com.pettagam.app.ui.TextInput
import com.pettagam.app.ui.tap
import kotlin.math.abs

private val FILTERS = listOf(Choice("all", "All"), Choice("expense", "Spent"), Choice("income", "Earned"), Choice("transfer", "Transfers"))

/**
 * The month as a pulse (in above the line, out below), then every entry under its day, straight on the page.
 * A lazy list: a busy month has hundreds of entries, and only those in view are built.
 */
@Composable
fun TransactionsScreen() {
  val t = theme
  var offset by rememberSaveable { mutableIntStateOf(0) }
  var search by rememberSaveable { mutableStateOf("") }
  var filter by rememberSaveable { mutableStateOf("all") }
  /** A day picked on the strip, 0-based; everything below shows only that day. */
  var day by rememberSaveable { mutableStateOf<Int?>(null) }
  val range = monthRange(offset)
  val rows = useLiveQuery(listOf("transactions", "accounts", "categories"), range.start, search, keep = "activity") {
    listTransactions(it, from = range.start, to = range.end, search = search.trim().ifEmpty { null }, limit = 2000)
  }.data
  val all = rows ?: emptyList()
  val length = calendarOf(range.start).getActualMaximum(Calendar.DAY_OF_MONTH)
  val (inflow, outflow) = remember(all, length) {
    val i = DoubleArray(length); val o = DoubleArray(length)
    for (r in all) (calendarOf(r.date).get(Calendar.DAY_OF_MONTH) - 1).coerceIn(0, length - 1).let { d -> if (r.type == "income") i[d] += r.amount else if (r.type == "expense") o[d] += r.amount }
    i.toList() to o.toList()
  }
  val inDay = remember(all, day) { if (day == null) all else all.filter { calendarOf(it.date).get(Calendar.DAY_OF_MONTH) - 1 == day } }
  val earned = inDay.filter { it.type == "income" }.sumOf { it.amount }
  val spent = inDay.filter { it.type == "expense" }.sumOf { it.amount }
  val saved = earned - spent
  val days = remember(inDay, filter) { daysOf(if (filter == "all") inDay else inDay.filter { it.type == filter }) }
  val now = remember { System.currentTimeMillis() }
  val q = search.trim()

  val list = rememberLazyListState()
  TabPage({ list.canScrollBackward }) { LazyColumn(
    Modifier.fillMaxSize().background(t.canvas).statusBarsPadding().imePadding(),
    state = list, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 172.dp),
  ) {
    item("top") {
      Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
          Column {
            Text("Activity", variant = Variant.Eyebrow)
            Text(SimpleDateFormat("MMMM", Locale.ENGLISH).format(Date(range.start)), Modifier.semantics { heading() }, weight = 600, px = 34, line = 42, letterSpacing = -1, maxLines = 1)
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${calendarOf(range.start).get(Calendar.YEAR)}", variant = Variant.Label, family = FontFigures)
            Step("chevronLeft", "Previous month", true) { day = null; offset-- }
            Step("chevronRight", "Next month", offset < 0) { day = null; offset++ }
          }
        }
        PulseStrip(
          inflow, outflow, if (offset == 0) calendarOf(now).get(Calendar.DAY_OF_MONTH) - 1 else null, day, { day = it },
          "${money(earned)} in and ${money(spent)} out, day by day",
        )
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
          Reading("In", money(earned), Modifier.weight(1f), if (earned != 0.0) t.success else null)
          Reading("Out", money(spent), Modifier.weight(1f))
          Reading(if (saved >= 0) "Kept" else "Overspent", money(abs(saved)), Modifier.weight(1f), if (saved < 0) t.danger else null)
        }
        Row(Modifier.padding(top = 4.dp).background(t.fill, RadiusInput).fillMaxWidth().height(42.dp).padding(horizontal = 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
          Icon("search", 17, t.fgMuted)
          TextInput(
            search, { search = it }, Modifier.weight(1f).semantics { contentDescription = "Search transactions" },
            placeholder = "Search merchant, note or category", imeAction = ImeAction.Search, autoCorrect = false,
          )
          if (search.isNotEmpty()) Box(Modifier.tap("Clear search") { search = "" }.padding(4.dp)) { Icon("close", 16, t.fgMuted, 2f) }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
          TextTabs(FILTERS, filter, { filter = it }, Modifier.weight(1f))
          if (day != null) Row(
            Modifier.pressable(0.95f, "selection", label = "Show the whole month") { day = null }.background(t.fill, CircleShape).padding(start = 10.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
            Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
          ) {
            Text(dayMonth(range.start + day!! * 86_400_000L + 43_200_000L, false), variant = Variant.Caption, weight = 600, tone = Tone.Default)
            Icon("close", 12, t.fgMuted, 2.2f)
          }
        }
      }
    }

    if (rows != null && days.isEmpty()) item("empty") {
      val plain = q.isEmpty() && filter == "all" && day == null
      Empty(
        if (q.isNotEmpty()) "Nothing matches “$q”${if (day != null) " on this day" else " this month"}." else if (day != null) "Nothing on this day." else if (plain) "Nothing recorded this month yet." else "Nothing of this kind this month.",
        art = if (q.isNotEmpty()) "search" else "transactions",
        action = if (plain) ({ Button("Add transaction", { router.push("/transaction-form") }, size = ButtonSize.Sm, icon = "plus") }) else null,
      )
    }
    for (d in days) {
      item("d${d.key}") { DayHead(d, now) }
      items(d.rows, { it.id }) { TxnRowItem(it) }
    }
  } }
}

@Composable
private fun Step(icon: String, label: String, enabled: Boolean, onPress: () -> Unit) = Box(
  Modifier.pressable(0.9f, "selection", enabled, label, onPress = onPress).background(theme.fill, CircleShape).size(40.dp), Alignment.Center,
) { Icon(icon, 18, if (enabled) theme.fg else theme.fgSubtle.copy(alpha = 0.5f), 2.2f) }
