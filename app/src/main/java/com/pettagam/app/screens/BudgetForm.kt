package com.pettagam.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pettagam.app.App
import com.pettagam.app.budget.averageSpend
import com.pettagam.app.budget.listBudgets
import com.pettagam.app.budget.monthSpend
import com.pettagam.app.budget.roundBudget
import com.pettagam.app.components.CategoryPicker
import com.pettagam.app.components.Option
import com.pettagam.app.db.Budget
import com.pettagam.app.db.getBudget
import com.pettagam.app.db.listCategories
import com.pettagam.app.db.save
import com.pettagam.app.db.softDelete
import com.pettagam.app.db.useLiveQuery
import com.pettagam.app.lib.haptic
import com.pettagam.app.lib.money
import com.pettagam.app.lib.monthRange
import com.pettagam.app.nav.Params
import com.pettagam.app.nav.StackOptions
import com.pettagam.app.nav.router
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.AmountInput
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.ui.Card
import com.pettagam.app.ui.DialogButton
import com.pettagam.app.ui.FormSection
import com.pettagam.app.ui.RadiusChip
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.dialog
import com.pettagam.app.ui.tap
import com.pettagam.app.ui.toast
import kotlinx.coroutines.launch

/** The overall budget's value in the category picker (it has no category id). */
private const val OVERALL = "__overall"

private data class BudgetHint(val last: Double, val avg: Double)

@Composable
fun BudgetFormScreen(p: Params) {
  val paramId = p["id"]
  val categories = useLiveQuery(listOf("categories")) { d -> listCategories(d) }.data
  val budgets = useLiveQuery(listOf("budgets")) { d -> listBudgets(d) }.data
  var existingId by rememberSaveable { mutableStateOf<String?>(null) }
  var target by rememberSaveable { mutableStateOf(if (p["overall"] != null) OVERALL else p["categoryId"]) }
  var amount by rememberSaveable { mutableStateOf("") }
  var loaded by rememberSaveable { mutableStateOf(false) }
  // One save per visit: a double tap must not add the row twice or go back two screens.
  var saving by remember { mutableStateOf(false) }

  LaunchedEffect(paramId) {
    if (paramId == null || loaded) return@LaunchedEffect
    App.dbReady.await()
    val b = getBudget(App.db, paramId) ?: return@LaunchedEffect
    existingId = b.id
    target = b.categoryId ?: OVERALL
    amount = java.math.BigDecimal.valueOf(b.amount).stripTrailingZeros().toPlainString()
    loaded = true
  }
  val existing = existingId

  // Hint: what this target actually costs, so the limit is grounded in habits.
  val catId = if (target == OVERALL) null else target
  val hint = useLiveQuery(listOf("transactions"), target) { d ->
    if (target == null) null
    else {
      val last = monthRange(-1)
      val lastMonth = monthSpend(d, last.start, last.end)
      val avg = averageSpend(d, 3)
      BudgetHint(
        last = if (catId == null) lastMonth.total else lastMonth.byCategory[catId] ?: 0.0,
        avg = if (catId == null) avg.total else avg.byCategory[catId] ?: 0.0,
      )
    }
  }.data

  val taken = (budgets ?: emptyList()).filter { it.id != existing }.map { it.categoryId ?: OVERALL }.toSet()
  val options = (if (OVERALL in taken) emptyList() else listOf(Option(value = OVERALL, label = "All spending", icon = "pie"))) +
    (categories ?: emptyList()).filter { it.kind == "expense" && it.id !in taken }.map { Option(value = it.id, label = it.name, color = it.color, icon = it.icon) }
  val targetName = if (target == OVERALL) "All spending" else categories?.find { it.id == target }?.name ?: "Choose"
  val amt = amount.replace(",", "").trim().toDoubleOrNull()?.takeIf { !it.isNaN() } ?: 0.0

  fun onSave() {
    if (saving) return
    val t = target ?: return dialog("Choose what this budget is for")
    if (amt <= 0) return dialog("Enter a monthly amount")
    if (t in taken) return dialog("Already set", "$targetName already has a budget. Edit that one instead.")
    saving = true
    App.scope.launch {
      save(App.db, Budget(id = existing ?: "", categoryId = catId, amount = amt))
      haptic.success()
      toast.success("$targetName: ${money(amt)} a month")
      router.back()
    }
  }

  fun onRemove() = dialog(
    "Remove this budget?", "Your spending stays; only the limit goes.",
    listOf(
      DialogButton("Cancel", "cancel"),
      DialogButton("Remove", "destructive") {
        App.scope.launch {
          softDelete(App.db, "budgets", existing!!)
          toast.info("Budget removed")
          router.back()
        }
      },
    ),
  )

  Screen {
    StackOptions(title = if (existing != null) "Edit budget" else "New budget")

    FormSection {
      if (existing != null) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text("Budget for", variant = Variant.Small)
          Text(targetName, variant = Variant.Heading)
        }
      } else {
        CategoryPicker(label = "Budget for", options = options, value = target, onChange = { target = it }, createKind = "expense")
      }
    }

    Card(padded = false) {
      Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 20.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
        Text("Monthly limit", variant = Variant.Small)
        AmountInput(amount, { amount = it }, autoFocus = paramId == null, label = "Monthly limit in rupees")
        if (hint != null && (hint.last > 0 || hint.avg > 0)) {
          Column(Modifier.padding(top = 4.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
            Text("Last month ${money(hint.last)} · 3-month average ${money(hint.avg)}", variant = Variant.Caption, tabular = true)
            if (hint.avg > 0) {
              Box(
                Modifier.tap {
                  haptic.selection()
                  amount = roundBudget(hint.avg).let { java.math.BigDecimal.valueOf(it).stripTrailingZeros().toPlainString() }
                }.clip(RadiusChip).background(theme.primarySoft).padding(horizontal = 12.dp, vertical = 4.dp),
              ) {
                Text("Use ${money(roundBudget(hint.avg))}", variant = Variant.Small, weight = 500, tone = Tone.Primary)
              }
            }
          }
        }
      }
    }

    Text(
      "Resets on the 1st of every month. You’ll see a note when you reach 80% and when you go over.",
      Modifier.fillMaxWidth(), Variant.Caption, align = TextAlign.Center,
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Button(if (existing != null) "Save changes" else "Set budget", { onSave() }, size = ButtonSize.Lg, fullWidth = true)
      if (existing != null) {
        Box(Modifier.fillMaxWidth().tap { onRemove() }.padding(vertical = 10.dp), Alignment.Center) {
          Text("Remove budget", variant = Variant.Label, tone = Tone.Danger)
        }
      }
    }
  }
}
