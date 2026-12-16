package com.pettagam.app.screens

import com.pettagam.app.ui.GlowOrb
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import com.pettagam.app.theme.hex
import com.pettagam.app.db.Category
import com.pettagam.app.components.categoryIcon
import com.pettagam.app.components.Icon
import com.pettagam.app.ui.pressable
import com.pettagam.app.ui.Size
import com.pettagam.app.ui.RadiusCard
import com.pettagam.app.ui.GroupLabel
import com.pettagam.app.ui.rememberSheetRef
import com.pettagam.app.ui.Sheet
import com.pettagam.app.ui.IconTile
import com.pettagam.app.ui.RowDivider
import com.pettagam.app.ui.FormPanel
import com.pettagam.app.ui.BigAmount
import com.pettagam.app.ui.glow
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
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.ui.DialogButton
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
  var amount by rememberSaveable { mutableStateOf(p["amount"]?.ifEmpty { null } ?: "") }
  var loaded by rememberSaveable { mutableStateOf(false) }
  // One save per visit: a double tap must not add the row twice or go back two screens.
  var saving by remember { mutableStateOf(false) }

  LaunchedEffect(paramId) {
    if (paramId == null || loaded) return@LaunchedEffect
    App.dbReady.await()
    val b = getBudget(App.db, paramId) ?: return@LaunchedEffect
    existingId = b.id
    target = b.categoryId ?: OVERALL
    if (p["amount"].isNullOrEmpty()) amount = java.math.BigDecimal.valueOf(b.amount).stripTrailingZeros().toPlainString()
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

  val sheet = rememberSheetRef()
  val cat = categories?.find { it.id == target }
  val tint = if (cat != null) hex(cat.color) else theme.primary
  val per = amt / 30

  Screen(footer = { Button(if (existing != null) "Save changes" else "Set budget", { onSave() }, size = ButtonSize.Lg, fullWidth = true, icon = if (existing != null) "check" else "plus") }) {
    StackOptions(title = if (existing != null) "Edit budget" else "New budget")

    // What it's for, lit in its colour. A new budget taps it to choose; an existing one keeps its target.
    Column(
      Modifier.fillMaxWidth().let { if (existing == null) it.pressable(0.98f, label = "Budget for: $targetName") { sheet.present() } else it }
        .glow(tint, hero = true).padding(horizontal = 16.dp, vertical = 22.dp),
      Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally,
    ) {
      GlowOrb(if (target == OVERALL) "pie" else cat?.let { categoryIcon(it.name, null, it.icon) } ?: "plus", tint)
      Text("BUDGET FOR", variant = Variant.Eyebrow, color = tint)
      Text(if (target == null) "Choose a category" else targetName, variant = Variant.Heading, maxLines = 1)
      if (existing == null) Text(if (target == null) "Tap to choose" else "Tap to change", variant = Variant.Small, tone = Tone.Primary)
    }

    Column(Modifier.fillMaxWidth().padding(top = 10.dp), Arrangement.spacedBy(2.dp)) {
      Text("Monthly limit", variant = Variant.Eyebrow)
      BigAmount(amount, { amount = it }, "Monthly limit in rupees")
      Text(if (amt > 0) "About ${money(per)} a day · resets on the 1st" else "Resets on the 1st of every month", variant = Variant.Small, tabular = true)
    }

    if (hint != null && (hint.last > 0 || hint.avg > 0)) FormPanel("From your spending", "You’ll see a note when you reach 80% and when you go over.") {
      InfoRow("Last month", money(hint.last))
      RowDivider()
      InfoRow("3-month average", money(hint.avg))
      if (hint.avg > 0) {
        val suggested = roundBudget(hint.avg)
        RowDivider()
        Row(
          Modifier.fillMaxWidth().pressable(0.99f, label = "Use ${money(suggested)}") {
            haptic.selection()
            amount = java.math.BigDecimal.valueOf(suggested).stripTrailingZeros().toPlainString()
          }.heightIn(min = 52.dp).padding(horizontal = 16.dp),
          Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
        ) {
          Icon("bulb", 18, theme.primary)
          Text("Use ${money(suggested)} a month", Modifier.weight(1f), weight = 600, tone = Tone.Primary, tabular = true)
          Icon("chevronRight", 16, theme.primary)
        }
      }
    } else Text("You’ll see a note when you reach 80% and when you go over.", variant = Variant.Caption)

    if (existing != null) {
      Box(Modifier.fillMaxWidth().tap { onRemove() }.padding(vertical = 10.dp), Alignment.Center) {
        Text("Remove budget", variant = Variant.Label, tone = Tone.Danger)
      }
    }
  }

  Sheet(sheet, "Budget for", scrollable = true, height = 0.7f) {
    TargetChoices(categories ?: emptyList(), taken, target) { t ->
      if (t != target) haptic.selection()
      target = t
      sheet.dismiss()
    }
  }
}

@Composable
private fun InfoRow(label: String, value: String) = Row(
  Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
  Text(label, Modifier.weight(1f), tone = Tone.Muted)
  Text(value, weight = 600, size = Size.Xl2, tabular = true)
}

/** What a budget can be for: all spending on top, then each expense category as a lit tile, the one you spend most on first. */
@Composable
private fun TargetChoices(categories: List<Category>, taken: Set<String>, value: String?, onPick: (String) -> Unit) {
  val avg = useLiveQuery(listOf("transactions")) { averageSpend(it, 3) }.data
  val c = theme
  if (OVERALL !in taken) Row(
    Modifier.fillMaxWidth().pressable(0.98f, label = "All spending", selected = value == OVERALL) { onPick(OVERALL) }
      .glow(c.primary).let { if (value == OVERALL) it.border(1.5.dp, c.primary, RadiusCard) else it }.padding(14.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
  ) {
    IconTile("pie", color = c.primary, size = 44)
    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
      Text("All spending", weight = 600, size = Size.Lg)
      Text(avg?.let { "One limit for the whole month · about ${money(it.total)} a month" } ?: "One limit for the whole month", variant = Variant.Small, maxLines = 1)
    }
  }
  val cats = categories.filter { it.kind == "expense" && it.id !in taken }.sortedByDescending { avg?.byCategory?.get(it.id) ?: 0.0 }
  if (cats.isNotEmpty()) GroupLabel("Categories", Modifier.padding(top = 6.dp))
  for (row in (cats.map<Category, Category?> { it } + listOf(null)).chunked(3)) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
    for (cat in row) {
      if (cat == null) Column(
        Modifier.weight(1f).pressable(0.96f, label = "New category") { router.push("/category-form", "kind" to "expense") }
          .clip(RadiusCard).border(1.dp, c.lineStrong, RadiusCard).height(108.dp).padding(10.dp),
        Arrangement.spacedBy(8.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
      ) {
        Box(Modifier.size(36.dp).background(c.primarySoft, CircleShape), Alignment.Center) { Icon("plus", 18, c.primary, 2.2f) }
        Text("New", variant = Variant.Caption, weight = 600, tone = Tone.Primary)
      } else {
        val tint = hex(cat.color)
        val a = avg?.byCategory?.get(cat.id) ?: 0.0
        Column(
          Modifier.weight(1f).pressable(0.96f, label = cat.name, selected = cat.id == value) { onPick(cat.id) }
            .glow(tint).let { if (cat.id == value) it.border(1.5.dp, tint, RadiusCard) else it }.height(108.dp).padding(10.dp),
          Arrangement.SpaceBetween,
        ) {
          IconTile(categoryIcon(cat.name, null, cat.icon), color = tint, size = 36)
          Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(cat.name, variant = Variant.Caption, weight = 600, tone = Tone.Default, maxLines = 1)
            Text(if (a > 0) "${money(a)}/mo" else "No spending", variant = Variant.Caption, tabular = true, maxLines = 1)
          }
        }
      }
    }
    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
  }
}
