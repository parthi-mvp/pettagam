package com.pettagam.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pettagam.app.components.EmptyArt
import com.pettagam.app.components.Icon
import com.pettagam.app.components.categoryIcon
import com.pettagam.app.db.Category
import com.pettagam.app.db.CategoryUse
import com.pettagam.app.db.categoryUse
import com.pettagam.app.db.listCategories
import com.pettagam.app.db.useLiveQuery
import com.pettagam.app.lib.money
import com.pettagam.app.lib.monthRange
import com.pettagam.app.nav.Params
import com.pettagam.app.nav.StackOptions
import com.pettagam.app.nav.router
import com.pettagam.app.theme.hex
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.Choice
import com.pettagam.app.ui.IconTile
import com.pettagam.app.ui.RadiusCard
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.SearchBox
import com.pettagam.app.ui.SegmentedControl
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.glow
import com.pettagam.app.ui.pressable

private val KINDS = listOf(Choice("expense", "Expense"), Choice("income", "Income"))

/** Categories as a grid of tiles, each lit in its own colour, busiest this month first, with the month's split on top. */
@Composable
fun CategoriesScreen(@Suppress("UNUSED_PARAMETER") p: Params) {
  var kind by rememberSaveable { mutableStateOf("expense") }
  var query by rememberSaveable { mutableStateOf("") }
  val q = query.trim().lowercase()
  val month = remember { monthRange(0) }
  val categories = useLiveQuery(listOf("categories")) { listCategories(it) }.data
  val use = useLiveQuery(listOf("transactions"), month.start) { categoryUse(it, month.start, month.end) }.data ?: emptyMap()
  val ofKind = (categories ?: emptyList()).filter { it.kind == kind }
    .sortedWith(compareByDescending<Category> { use[it.id]?.total ?: 0.0 }.thenBy { it.name.lowercase() })
  val list = ofKind.filter { q.isEmpty() || it.name.lowercase().contains(q) }
  val total = ofKind.sumOf { use[it.id]?.total ?: 0.0 }

  val add: @Composable () -> Unit = remember(kind) {
    @Composable { Button("Add", { router.push("/category-form", "kind" to kind) }, variant = ButtonVariant.Tinted, size = ButtonSize.Sm, icon = "plus") }
  }
  StackOptions(headerRight = add)

  Screen {
    SegmentedControl(KINDS, kind, { kind = it })
    if (categories != null && q.isEmpty()) MonthSplit(kind, total, ofKind, use)
    SearchBox(query, { query = it }, "Search $kind categories")

    if (categories != null) Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
      for (pair in (list.map<Category, Category?> { it } + if (q.isEmpty()) listOf(null) else emptyList()).chunked(2)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
          for (c in pair) {
            if (c == null) NewTile(kind, Modifier.weight(1f))
            else key(c.id) { CategoryTile(c, use[c.id], total, Modifier.weight(1f)) }
          }
          if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
      }
    }
    if (categories != null && q.isNotEmpty() && list.isEmpty()) {
      Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
        EmptyArt("search")
        Text("No $kind category matches “${query.trim()}”", variant = Variant.Muted, align = TextAlign.Center)
      }
    }
  }
}

/** This month's total for the kind, and one bar split into each category's share, in its colour. */
@Composable
private fun MonthSplit(kind: String, total: Double, cats: List<Category>, use: Map<String, CategoryUse>) {
  val c = theme
  val used = cats.filter { (use[it.id]?.total ?: 0.0) > 0 }
  Column(
    Modifier.fillMaxWidth().clip(RadiusCard).background(c.surface).let { if (c.dark) it else it.border(1.dp, c.line, RadiusCard) }.padding(16.dp),
    Arrangement.spacedBy(10.dp),
  ) {
    Text(if (kind == "income") "Earned this month" else "Spent this month", variant = Variant.Eyebrow)
    Text(money(total), weight = 600, px = 30, line = 36, letterSpacing = -0.8, tabular = true)
    Row(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(c.fill), Arrangement.spacedBy(2.dp)) {
      for (cat in used) Box(Modifier.weight(((use[cat.id]?.total ?: 0.0) / total).toFloat().coerceAtLeast(0.01f)).height(8.dp).background(hex(cat.color)))
    }
    Text(
      if (used.isEmpty()) "Nothing in ${cats.size} categories yet this month"
      else "${used.size} of ${cats.size} categories used · most in ${used.first().name}",
      variant = Variant.Small, maxLines = 1,
    )
  }
}

@Composable
private fun CategoryTile(cat: Category, use: CategoryUse?, total: Double, modifier: Modifier) {
  val c = theme
  val tint = hex(cat.color)
  val share = if (use != null && total > 0) (use.total / total).toFloat() else 0f
  Column(
    modifier.pressable(0.97f, label = cat.name) { router.push("/category-form", "id" to cat.id) }.glow(tint).height(136.dp).padding(14.dp),
    Arrangement.SpaceBetween,
  ) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Top) {
      IconTile(categoryIcon(cat.name, null, cat.icon), color = tint, size = 40)
      // Seeded categories have fixed "cat-…" ids (db/Schema.kt).
      if (cat.id.startsWith("cat-")) Text("Default", variant = Variant.Caption, tone = Tone.Subtle)
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(cat.name, weight = 600, maxLines = 1)
      Text(
        if (use == null) "Nothing this month" else "${money(use.total)} · ${use.count} ${if (use.count == 1) "entry" else "entries"}",
        variant = Variant.Small, tabular = true, maxLines = 1,
      )
    }
    Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(c.fill)) {
      if (share > 0f) Box(Modifier.fillMaxWidth(share.coerceAtLeast(0.03f)).height(3.dp).background(tint))
    }
  }
}

@Composable
private fun NewTile(kind: String, modifier: Modifier) {
  val c = theme
  Column(
    modifier.pressable(0.97f, label = "New $kind category") { router.push("/category-form", "kind" to kind) }.clip(RadiusCard)
      .border(1.dp, c.lineStrong, RadiusCard).height(136.dp).padding(14.dp),
    Arrangement.spacedBy(10.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
  ) {
    Box(Modifier.size(40.dp).background(c.primarySoft, CircleShape), Alignment.Center) { Icon("plus", 20, c.primary, 2.2f) }
    Text("New category", weight = 600, tone = Tone.Primary)
  }
}
