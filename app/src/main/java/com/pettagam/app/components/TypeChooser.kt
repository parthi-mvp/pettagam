package com.pettagam.app.components

import androidx.compose.ui.Alignment
import com.pettagam.app.ui.Size
import com.pettagam.app.ui.FormPanel
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.pettagam.app.lib.haptic
import com.pettagam.app.nav.StackOptions
import com.pettagam.app.theme.hex
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.GroupLabel
import com.pettagam.app.ui.IconTile
import com.pettagam.app.ui.OptionRow
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.SearchBox
import com.pettagam.app.ui.Sheet
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.pressable
import com.pettagam.app.ui.rememberSheetRef

/**
 * The kinds of a thing you can add (an investment, an account): `common` are shown as cards, the rest by `groups`
 * (anything ungrouped under "Other"); `colors` = each kind's tint (hex).
 */
class TypeChoices(
  val options: List<PickerOption>, val common: List<String>, val groups: List<Pair<String, List<String>>>, val colors: Map<String, String>, val searchHint: String,
)

/** Step one of adding: a page that asks what kind it is. */
@Composable
fun TypePage(choices: TypeChoices, title: String, onPick: (String) -> Unit) {
  Screen {
    StackOptions(title = title)
    Text("What are you adding?", variant = Variant.Title, px = 22)
    TypeList(choices, null, onPick)
  }
}

/** In the form: the kind chosen, and a sheet (70% high) to change it. */
@Composable
fun TypeRow(choices: TypeChoices, value: String, onChange: (String) -> Unit) {
  val sheet = rememberSheetRef()
  val o = choices.options.first { it.value == value }
  FormPanel {
    Row(
      Modifier.fillMaxWidth().pressable(0.99f, label = "Type: ${o.label}. Change") { sheet.present() }.padding(horizontal = 16.dp, vertical = 10.dp),
      Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
      TypeIcon(choices, o, 40)
      Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
        Text(o.label, weight = 600, size = Size.Lg, maxLines = 1)
        if (!o.description.isNullOrEmpty()) Text(o.description, variant = Variant.Small, maxLines = 1)
      }
      Text("Change", variant = Variant.Label, tone = Tone.Primary)
    }
  }
  Sheet(sheet, "What are you adding?", scrollable = true, height = 0.7f) {
    TypeList(choices, value) { if (it != value) haptic.selection(); onChange(it); sheet.dismiss() }
  }
}

@Composable
fun TypeIcon(choices: TypeChoices, o: PickerOption, size: Int = 36) = IconTile(o.icon, color = choices.colors[o.value]?.let { hex(it) }, size = size)

/** Every kind, with a search: the ones people add most as cards, then the rest by group as rows. */
@Composable
private fun TypeList(choices: TypeChoices, value: String?, onPick: (String) -> Unit) {
  var query by remember { mutableStateOf("") }
  SearchBox(query, { query = it }, choices.searchHint)
  val q = query.trim()
  val hits = choices.options.filter { q.isEmpty() || it.label.contains(q, true) || it.description.orEmpty().contains(q, true) }
  fun pick(t: String) { query = ""; onPick(t) }
  if (q.isEmpty()) Column(Modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.spacedBy(8.dp)) {
    GroupLabel("Most added")
    for (pair in choices.common.map { t -> choices.options.first { it.value == t } }.chunked(2)) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
      for (o in pair) TypeCard(choices, o, o.value == value, Modifier.weight(1f)) { pick(o.value) }
      if (pair.size == 1) Spacer(Modifier.weight(1f))
    }
  }
  val known = choices.groups.flatMap { it.second }.toSet()
  for ((title, types) in choices.groups + ("Other" to choices.options.map { it.value }.filter { it !in known })) {
    val group = hits.filter { it.value in types && (q.isNotEmpty() || it.value !in choices.common) }
    if (group.isNotEmpty()) Column(Modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.spacedBy(6.dp)) {
      GroupLabel(title)
      for (o in group) OptionRow(o.label, { pick(o.value) }, subtitle = o.description, active = o.value == value) { TypeIcon(choices, o) }
    }
  }
  if (hits.isEmpty()) Text("Nothing matches “$q”.", variant = Variant.Muted)
}

@Composable
private fun TypeCard(choices: TypeChoices, o: PickerOption, on: Boolean, modifier: Modifier, onPress: () -> Unit) {
  val c = theme
  val shape = RoundedCornerShape(16.dp)
  Column(
    modifier.pressable(0.97f, role = Role.Button, selected = on, label = o.label, onPress = onPress).clip(shape).background(if (on) c.primarySoft else c.surface)
      .border(1.dp, if (on) c.primary else c.line, shape).height(118.dp).padding(14.dp),
    Arrangement.spacedBy(10.dp),
  ) {
    TypeIcon(choices, o, 40)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(o.label, weight = 600, maxLines = 1)
      if (!o.description.isNullOrEmpty()) Text(o.description, variant = Variant.Small, maxLines = 2)
    }
  }
}
