package com.pettagam.app.screens

import com.pettagam.app.ui.glow
import com.pettagam.app.theme.theme
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import com.pettagam.app.budget.CategoryBudget
import com.pettagam.app.components.Icon
import com.pettagam.app.components.RingGauge
import com.pettagam.app.components.TickGauge
import com.pettagam.app.lib.calendarOf
import com.pettagam.app.theme.FontFigures
import com.pettagam.app.ui.Headline
import com.pettagam.app.ui.Panel
import com.pettagam.app.ui.Reading
import java.util.Calendar
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pettagam.app.App
import com.pettagam.app.budget.BudgetStatus
import com.pettagam.app.budget.averageSpend
import com.pettagam.app.budget.budgetOverview
import com.pettagam.app.budget.listBudgets
import com.pettagam.app.budget.roundBudget
import com.pettagam.app.components.categoryIcon
import com.pettagam.app.db.Budget
import com.pettagam.app.db.save
import com.pettagam.app.db.str
import com.pettagam.app.db.useLiveQuery
import com.pettagam.app.lib.haptic
import com.pettagam.app.lib.money
import com.pettagam.app.lib.monthRange
import com.pettagam.app.nav.Params
import com.pettagam.app.nav.StackOptions
import com.pettagam.app.nav.router
import com.pettagam.app.theme.hex
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.Empty
import com.pettagam.app.ui.GroupLabel
import com.pettagam.app.ui.MonthSwitcher
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.pressable
import com.pettagam.app.ui.toast
import kotlinx.coroutines.launch

@Composable
fun BudgetsScreen(p: Params) {
  var offset by rememberSaveable { mutableIntStateOf(0) }
  val range = monthRange(offset)
  val start = range.start
  val end = range.end
  val data = useLiveQuery(listOf("budgets", "transactions", "categories"), start) { d -> budgetOverview(d, start, end) }.data
  var busy by remember { mutableStateOf(false) }
  val current = offset == 0

  // One tap from habits: last 3 months' average per category, rounded to a friendly number.
  fun suggest() {
    busy = true
    App.scope.launch {
      try {
        val db = App.db
        val avg = averageSpend(db, 3)
        val existing = listBudgets(db)
        val cats = db.all("SELECT id FROM categories WHERE deleted = 0 AND kind = 'expense'")
        val has = existing.map { it.categoryId }.toSet()
        var n = 0
        if (null !in has && avg.total > 0) {
          save(db, Budget(categoryId = null, amount = roundBudget(avg.total)))
          n++
        }
        for (c in cats) {
          val cid = c.str("id")!!
          val a = avg.byCategory[cid] ?: 0.0
          if (a >= 300 && cid !in has) {
            save(db, Budget(categoryId = cid, amount = roundBudget(a)))
            n++
          }
        }
        haptic.success()
        if (n != 0) toast.success("$n budget${if (n == 1) "" else "s"} set from your last 3 months", "Tap any of them to adjust.")
        else toast.info("Not enough spending in the last 3 months to suggest budgets")
      } finally {
        busy = false
      }
    }
  }

  val overall = data?.overall
  val cats = data?.categories ?: emptyList()
  val none = data != null && overall == null && cats.isEmpty()

  Screen {
    StackOptions(headerRight = { Button("Add", { router.push("/budget-form") }, size = ButtonSize.Sm, variant = ButtonVariant.Tinted, icon = "plus") })
    MonthSwitcher(offset) { offset = it }

    if (none) {
      Empty(
        "Set a monthly limit for all your spending, or for categories like Food and Shopping.\nPettagam shows what’s left and warns you before you go over.",
        art = "budgets",
        action = {
          Column(Modifier.width(IntrinsicSize.Max), Arrangement.spacedBy(8.dp)) {
            Button("Suggest from my last 3 months", { suggest() }, size = ButtonSize.Sm, icon = "bulb", loading = busy, fullWidth = true)
            Button("Set it myself", { router.push("/budget-form") }, size = ButtonSize.Sm, variant = ButtonVariant.Secondary, fullWidth = true)
          }
        },
      )
    }

    // Overall: the headline number is what's left (or how far over).
    if (overall != null) {
      val s = overall.status
      val over = s.state == "over"
      val days = calendarOf(start).getActualMaximum(Calendar.DAY_OF_MONTH)
      // Lit by how it's going: the brand colour, amber when near, red when over.
      val state = if (over) theme.danger else if (s.state == "near") theme.warning else theme.primary
      Column(
        Modifier.fillMaxWidth().pressable(0.99f, label = "Monthly budget, ${money(s.spent)} of ${money(s.limit)}") { router.push("/budget-form", "id" to overall.budget.id) }
          .glow(state, hero = true).padding(16.dp),
        Arrangement.spacedBy(14.dp),
      ) {
        Headline(if (over) "Over budget by" else "Left to spend", money(if (over) s.over else s.remaining), "${Math.round(s.used * 100)}% used", !over && s.state != "near", "of ${money(s.limit)}")
        TickGauge(s.used, if (over) theme.danger else if (s.state == "near") theme.warning else theme.primary, mark = if (current) (days - s.daysLeft + 1).toDouble() / days else null)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
          Reading("Spent", money(s.spent), Modifier.weight(1f))
          if (current) Reading("A day", money(s.perDay), Modifier.weight(1f))
          if (current) Reading("Days left", "${s.daysLeft}", Modifier.weight(1f))
        }
        Text(overallLine(s, current) + if (current) " The tall tick is today." else "", variant = Variant.Small)
      }
    } else if (data != null && cats.isNotEmpty()) {
      Button(
        "Set an overall monthly budget", { router.push("/budget-form", "overall" to "1") },
        variant = ButtonVariant.Tinted, icon = "plus", fullWidth = true,
      )
    }

    if (cats.isNotEmpty()) {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        GroupLabel("Categories")
        for (pair in cats.chunked(2)) Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) {
          for (b in pair) BudgetTile(b, Modifier.weight(1f).fillMaxHeight())
          if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
      }
    }

    if (!none && data != null) {
      Text(
        "Budgets reset on the 1st. Transfers like card bills and ATM withdrawals don’t count as spending.",
        Modifier.fillMaxWidth(), Variant.Caption, align = TextAlign.Center,
      )
    }
  }
}

/** A category: its icon inside a ring of what's used, and what is left. */
@Composable
private fun BudgetTile(b: CategoryBudget, modifier: Modifier) {
  val cat = b.category!!
  val s = b.status
  val over = s.state == "over"
  val ink = if (over) theme.danger else if (s.state == "near") theme.warning else hex(cat.color)
  Column(
    modifier.pressable(0.97f, label = "${cat.name} budget") { router.push("/budget-form", "id" to b.budget.id) }.glow(hex(cat.color)).padding(14.dp),
    Arrangement.spacedBy(10.dp),
  ) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
      RingGauge(s.used, ink, 48) { Icon(categoryIcon(cat.name, null, cat.icon), 20, hex(cat.color)) }
      Text("${Math.round(s.used * 100)}%", variant = Variant.Label, color = if (s.state == "ok") theme.fgMuted else ink)
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(cat.name, variant = Variant.Small, weight = 500, tone = Tone.Default, maxLines = 1)
      Text(money(if (over) s.over else s.remaining), Modifier.fillMaxWidth(), weight = 600, px = 20, line = 26, family = FontFigures, color = if (over) theme.danger else null, fit = true)
      Text("${if (over) "over" else "left"} of ${money(s.limit)}", variant = Variant.Caption, maxLines = 1)
    }
  }
}

private fun overallLine(s: BudgetStatus, current: Boolean): String {
  if (!current) return if (s.state == "over") "This month went over budget." else "This month stayed within budget."
  if (s.state == "over") return "Over budget with ${s.daysLeft} day${if (s.daysLeft == 1) "" else "s"} to go."
  if (s.projectedOver > 0) return "At this pace you’ll be ${money(s.projectedOver)} over by month end."
  return "${money(s.perDay)} a day for the next ${s.daysLeft} day${if (s.daysLeft == 1) "" else "s"}."
}
