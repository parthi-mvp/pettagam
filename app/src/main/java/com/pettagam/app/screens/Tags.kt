package com.pettagam.app.screens

import com.pettagam.app.ui.pressable
import com.pettagam.app.ui.glow
import com.pettagam.app.ui.IconTile
import com.pettagam.app.theme.theme
import com.pettagam.app.theme.hex
import com.pettagam.app.theme.FontFigures
import com.pettagam.app.db.TagTotal
import com.pettagam.app.catalog.CATEGORY_COLORS
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pettagam.app.db.tagTotals
import com.pettagam.app.db.useLiveQuery
import com.pettagam.app.lib.dateSpan
import com.pettagam.app.lib.money
import com.pettagam.app.nav.Params
import com.pettagam.app.nav.router
import com.pettagam.app.ui.Empty
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.SearchBox
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Variant

/** Every tag with what was spent under it: a trip's total cost, office spends still to claim back. */
@Composable
fun TagsScreen(p: Params) {
  val tags = useLiveQuery(listOf("transactions")) { tagTotals(it) }.data
  var query by rememberSaveable { mutableStateOf("") }
  val q = query.trim().lowercase()
  val shown = (tags ?: emptyList()).filter { q.isEmpty() || it.tag.lowercase().contains(q) }

  Screen {
    Text(
      "Tags group spending across categories: a trip, a wedding, office expenses to claim back. Add them to any transaction, below the note.",
      variant = Variant.Small,
    )
    if (tags != null && tags.isNotEmpty()) SearchBox(query, { query = it }, "Search tags")
    if (tags != null && tags.isEmpty()) {
      Empty("No tags yet. Open a transaction and add one, like “Goa trip”.", art = "tags")
    } else if (q.isNotEmpty() && shown.isEmpty()) {
      Empty("No tag matches “${query.trim()}”", art = "search")
    } else {
      val most = (tags ?: emptyList()).maxOfOrNull { it.spent } ?: 0.0
      Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        for (pair in shown.chunked(2)) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
          for (t in pair) key(t.tag) { TagTile(t, most, Modifier.weight(1f)) }
          if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
      }
    }
  }
}

/** Tags have no colour of their own: the name picks one, so a tag keeps its colour everywhere and every time. */
private fun tagColor(tag: String) = hex(CATEGORY_COLORS[Math.floorMod(tag.lowercase().hashCode(), CATEGORY_COLORS.size)])

/** A tag, lit in its colour: what was spent under it, when, and a bar against the tag with the most spending. */
@Composable
private fun TagTile(t: TagTotal, most: Double, modifier: Modifier) {
  val tint = tagColor(t.tag)
  val onlyIn = t.spent <= 0 && t.earned > 0
  Column(
    modifier.pressable(0.97f, label = "${t.tag}, ${if (onlyIn) "${money(t.earned)} in" else "${money(t.spent)} spent"}") { router.push("/tag", "name" to t.tag) }
      .glow(tint).heightIn(min = 164.dp).padding(14.dp),
    Arrangement.spacedBy(10.dp),
  ) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Top) {
      IconTile("tag", color = tint, size = 36)
      Text("${t.count} ${if (t.count == 1) "entry" else "entries"}", variant = Variant.Caption, tabular = true)
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(t.tag, weight = 600, maxLines = 1)
      Text(if (onlyIn) "+${money(t.earned)}" else money(t.spent), Modifier.fillMaxWidth(), weight = 600, px = 20, line = 26, family = FontFigures, color = if (onlyIn) theme.success else null, fit = true)
      Text(if (!onlyIn && t.earned > 0) "+${money(t.earned)} in" else dateSpan(t.first, t.last), variant = Variant.Caption, maxLines = 1)
    }
    Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(theme.fill)) {
      if (t.spent > 0 && most > 0) Box(Modifier.fillMaxWidth((t.spent / most).toFloat().coerceIn(0.03f, 1f)).height(3.dp).background(tint))
    }
  }
}
