package com.pettagam.app.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pettagam.app.ai.aiReady
import com.pettagam.app.nav.router
import com.pettagam.app.sms.isSmsReadingAvailable
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.RadiusInput
import com.pettagam.app.ui.Sheet
import com.pettagam.app.ui.SheetRef
import com.pettagam.app.ui.Size
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.pressable

private class Action(val icon: String, val title: String, val subtitle: String, val path: String, val params: List<Pair<String, String?>> = emptyList(), val tone: String? = null)

private val ACTIONS = listOf(
  Action("bag", "Expense", "Money you spent", "/transaction-form", listOf("type" to "expense")),
  Action("bank", "Income", "Salary, interest, refunds", "/transaction-form", listOf("type" to "income")),
  Action("transfer", "Transfer or card payment", "Between your own accounts", "/transaction-form", listOf("type" to "transfer")),
  Action("trend", "Investment", "FD, chit, SIP, gold, stocks…", "/investment-type"),
  Action("card", "Account or card", "Bank, credit card, wallet, loan", "/account-type"),
)

private val DESCRIBE = Action("bulb", "Describe it", "Type it in your words or snap a bill; AI fills the form", "/transaction-form", listOf("describe" to "1"), "brass")

private val SMS = Action("sms", "Import bank SMS", "Turn alerts into entries", "/sms-import", tone = "brass")

/** The "+" sheet on Home: everything you can add, one tap away. */
@Composable
fun QuickAddSheet(ref: SheetRef) {
  val vault = theme.primary
  val brass = theme.brassFg
  val ai = aiReady()
  val actions = (if (ai) listOf(DESCRIBE) else emptyList()) + ACTIONS.take(3) + (if (isSmsReadingAvailable) listOf(SMS) else emptyList()) + ACTIONS.drop(3)

  Sheet(ref, title = "Add", subtitle = "Saved on this phone first, synced when online") {
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
      for (a in actions) {
        Row(
          Modifier.fillMaxWidth().pressable {
            ref.dismiss()
            router.push(a.path, *a.params.toTypedArray())
          }.padding(horizontal = 4.dp, vertical = 10.dp),
          Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
          Box(Modifier.size(44.dp).background(if (a.tone == "brass") theme.brassSoft else theme.primarySoft, RadiusInput), Alignment.Center) {
            Icon(a.icon, color = if (a.tone == "brass") brass else vault)
          }
          Column(Modifier.weight(1f)) {
            Text(a.title, weight = 500, size = Size.Lg)
            Text(a.subtitle, variant = Variant.Small)
          }
        }
      }
    }
  }
}
