package com.pettagam.app.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Alignment
import com.pettagam.app.lib.calendarOf
import com.pettagam.app.theme.FontFigures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pettagam.app.db.TxnRow
import com.pettagam.app.lib.dayLabel
import com.pettagam.app.lib.moneyExact
import com.pettagam.app.lib.monthLabel
import com.pettagam.app.lib.parseTags
import com.pettagam.app.lib.tidyName
import com.pettagam.app.nav.router
import com.pettagam.app.sms.viaLabel
import com.pettagam.app.theme.hex
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Card
import com.pettagam.app.ui.ListRow
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Variant
import java.util.Calendar

class Day(val key: String, val date: Long, val rows: MutableList<TxnRow>)

/** Newest first, as they come: rows of one calendar day together. */
fun daysOf(rows: List<TxnRow>): List<Day> {
  val days = mutableListOf<Day>()
  val cal = Calendar.getInstance()
  for (r in rows) {
    cal.timeInMillis = r.date
    val k = "${cal.get(Calendar.YEAR)}-${cal.get(Calendar.DAY_OF_YEAR)}"
    val last = days.lastOrNull()
    if (last?.key == k) last.rows += r else days += Day(k, r.date, mutableListOf(r))
  }
  return days
}

/** Transactions grouped by day: a day heading with that day's spend, then its rows, straight on the page. */
@Composable
fun TxnList(rows: List<TxnRow>) {
  val days = daysOf(rows)
  // Read once per mount; "Today" only needs day precision.
  val now = remember { System.currentTimeMillis() }
  val months = days.isNotEmpty() && monthLabel(days.first().date) != monthLabel(days.last().date)
  Column(Modifier.fillMaxWidth()) {
    for (d in days) key(d.key) {
      DayHead(d, now, months)
      for (r in d.rows) key(r.id) { TxnRowItem(r) }
    }
  }
}

/** The day as a big numeral, its name, and what went out, joined by a rule. `month`: named too, for a list that isn't of one month. */
@Composable
fun DayHead(d: Day, now: Long, month: Boolean = false) {
  val spent = d.rows.filter { it.type == "expense" }.sumOf { it.amount }
  val day = dayLabel(d.date, now).substringBefore(',')
  val name = if (month && !day.endsWith("day")) "$day, ${monthLabel(d.date)}" else day
  Row(Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 2.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
    Text("${calendarOf(d.date).get(Calendar.DAY_OF_MONTH)}", weight = 600, px = 24, line = 28, letterSpacing = -0.5, family = FontFigures)
    Text(name, variant = Variant.Label)
    Box(Modifier.weight(1f).height(1.dp).background(theme.line))
    if (spent > 0) Text("−${moneyExact(spent)}", variant = Variant.Label, tabular = true)
  }
}

@Composable
fun TxnRowItem(r: TxnRow) {
  val transfer = r.type == "transfer"
  val title = if (transfer) "${r.accountName} → ${r.toAccountName ?: "?"}"
  else tidyName(r.merchant ?: r.categoryName ?: if (r.type == "income") "Income" else "Expense")
  // Category first (what it was), then where it was paid from; the day heading carries the date.
  val tags = parseTags(r.txn.tags).map { "#$it" }
  // How it was paid (UPI, Card, NEFT…), when the SMS said so.
  val via = viaLabel(r.txn.via)
  val subtitle = (listOf(if (transfer) (if (r.isInvestment) "Investment" else "Transfer") else (r.categoryName ?: "Uncategorised"), if (transfer) null else r.accountName, via) + tags)
    .filter { !it.isNullOrEmpty() }.joinToString(" · ")
  ListRow(
    title,
    icon = categoryIcon(r.categoryName, r.type, r.categoryIcon),
    iconColor = if (transfer) null else r.categoryColor?.let { hex(it) },
    subtitle = subtitle,
    // Only money in is coloured: a list where every expense is red reads as a wall of warnings.
    right = "${if (r.type == "income") "+" else if (r.type == "expense") "−" else ""}${moneyExact(r.amount)}",
    rightColor = if (r.type == "income") theme.success else theme.fg,
    onPress = { router.push("/transaction-form", "id" to r.id) },
  )
}
