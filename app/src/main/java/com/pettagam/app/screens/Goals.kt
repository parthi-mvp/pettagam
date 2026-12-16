package com.pettagam.app.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pettagam.app.components.TickGauge
import com.pettagam.app.theme.theme
import com.pettagam.app.db.accountBalances
import com.pettagam.app.db.goalOf
import com.pettagam.app.db.useLiveQuery
import com.pettagam.app.lib.goalProgress
import com.pettagam.app.lib.money
import com.pettagam.app.nav.Params
import com.pettagam.app.nav.StackOptions
import com.pettagam.app.nav.router
import com.pettagam.app.ui.Amount
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.Card
import com.pettagam.app.ui.Empty
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun monthYear(t: Long) = SimpleDateFormat("MMM yyyy", Locale.ENGLISH).format(Date(t)).replace("Sep ", "Sept ")

@Composable
fun GoalsScreen(p: Params) {
  val goals = useLiveQuery(listOf("goals")) { d ->
    d.all("SELECT * FROM goals WHERE deleted = 0 ORDER BY COALESCE(target_date, 9e15), name").map(::goalOf)
  }.data
  val balances = useLiveQuery(listOf("accounts", "transactions")) { d -> accountBalances(d) }.data

  Screen {
    StackOptions(headerRight = { Button("Add", { router.push("/goal-form") }, size = ButtonSize.Sm, variant = ButtonVariant.Tinted) })
    if (goals != null && goals.isEmpty()) {
      Empty(
        "Save towards something: a trip, a phone, an emergency fund.\nPettagam shows how much to put aside each month.",
        art = "goals",
        action = { Button("Add a goal", { router.push("/goal-form") }, size = ButtonSize.Sm, icon = "plus") },
      )
    }
    for (g in goals ?: emptyList()) {
      val saved = if (g.accountId != null) balances?.get(g.accountId) ?: 0.0 else g.saved
      val pr = goalProgress(g.target, saved, g.targetDate)
      val line = when {
        pr.left == 0.0 -> "Reached"
        pr.late -> "${money(pr.left)} to go · the date has passed"
        pr.perMonth != null && pr.perMonth != 0.0 -> "${money(pr.perMonth)} a month to reach it by ${monthYear(g.targetDate!!)}"
        else -> "${money(pr.left)} to go"
      }
      Card(padded = false, onPress = { router.push("/goal-form", "id" to g.id) }) {
        Column(Modifier.fillMaxWidth().padding(14.dp), Arrangement.spacedBy(10.dp)) {
          Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Text(g.name, Modifier.weight(1f).alignByBaseline(), tone = Tone.Default, weight = 500, maxLines = 1)
            Text("${Math.round(pr.share * 100)}%", Modifier.alignByBaseline(), Variant.Caption, tabular = true)
          }
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Amount(money(pr.saved), Modifier.alignByBaseline(), size = 20, weight = 600)
            Text("of ${money(g.target)}", Modifier.alignByBaseline(), Variant.Small, tabular = true)
          }
          TickGauge(pr.share, if (pr.left == 0.0) theme.success else if (pr.late) theme.danger else theme.primary)
          Text(line, variant = Variant.Small, tone = if (pr.late) Tone.Danger else null, tabular = true)
        }
      }
    }
  }
}
