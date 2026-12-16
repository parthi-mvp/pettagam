package com.pettagam.app.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pettagam.app.components.EmptyArt
import com.pettagam.app.components.categoryIcon
import com.pettagam.app.db.listCategories
import com.pettagam.app.db.useLiveQuery
import com.pettagam.app.nav.Params
import com.pettagam.app.nav.StackOptions
import com.pettagam.app.nav.router
import com.pettagam.app.theme.hex
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.Card
import com.pettagam.app.ui.Choice
import com.pettagam.app.ui.Divider
import com.pettagam.app.ui.ListRow
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.SearchBox
import com.pettagam.app.ui.SegmentedControl
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Variant

private val KINDS = listOf(Choice("expense", "Expense"), Choice("income", "Income"))

@Composable
fun CategoriesScreen(p: Params) {
  var kind by rememberSaveable { mutableStateOf("expense") }
  var query by rememberSaveable { mutableStateOf("") }
  val q = query.trim().lowercase()
  val categories = useLiveQuery(listOf("categories")) { listCategories(it) }.data
  val list = (categories ?: emptyList()).filter { it.kind == kind && (q.isEmpty() || it.name.lowercase().contains(q)) }

  val add: @Composable () -> Unit = remember(kind) {
    @Composable { Button("Add", { router.push("/category-form", "kind" to kind) }, variant = ButtonVariant.Tinted, size = ButtonSize.Sm, icon = "plus") }
  }
  StackOptions(headerRight = add)

  Screen {
    SegmentedControl(KINDS, kind, { kind = it })
    SearchBox(query, { query = it }, "Search $kind categories")

    Card(padded = false, gap = 0.dp) {
      Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)) {
        list.forEachIndexed { i, c ->
          key(c.id) {
            if (i > 0) Divider()
            ListRow(
              c.name,
              icon = categoryIcon(c.name, null, c.icon),
              iconColor = hex(c.color),
              // Seeded categories have fixed "cat-…" ids (db/Schema.kt).
              subtitle = if (c.id.startsWith("cat-")) "Default" else null,
              onPress = { router.push("/category-form", "id" to c.id) },
            )
          }
        }
        if (categories != null && list.isEmpty()) {
          Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
            EmptyArt(if (q.isNotEmpty()) "search" else "tags")
            Text(
              if (q.isNotEmpty()) "No $kind category matches “${query.trim()}”" else "No $kind categories yet.",
              variant = Variant.Muted, align = TextAlign.Center,
            )
          }
        }
      }
    }
  }
}
