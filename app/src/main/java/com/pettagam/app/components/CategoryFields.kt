package com.pettagam.app.components

import com.pettagam.app.ui.GlowOrb
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.pettagam.app.catalog.CATEGORY_COLORS
import com.pettagam.app.catalog.SYMBOL_COUNT
import com.pettagam.app.catalog.findSymbols
import com.pettagam.app.lib.haptic
import com.pettagam.app.theme.hex
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Choice
import com.pettagam.app.ui.Field
import com.pettagam.app.ui.FormSection
import com.pettagam.app.ui.IconTile
import com.pettagam.app.ui.SearchBox
import com.pettagam.app.ui.SegmentedControl
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.glow
import com.pettagam.app.ui.pressable
import java.util.Locale
import kotlin.math.roundToInt

// shortcut: code-point ranges stand in for \p{Extended_Pictographic} (Android's regex only knows it from API 28+); swap for the regex at minSdk 28.
private fun pictographic(cp: Int) =
  cp in 0x1F000..0x1FAFF || cp in 0x1FC00..0x1FFFD || cp in 0x2600..0x27BF || cp in 0x2300..0x23FF || cp in 0x2B00..0x2BFF || cp in 0x2190..0x21FF ||
    cp in 0x25A0..0x25FF || cp in 0x2900..0x297F || cp == 0x00A9 || cp == 0x00AE || cp == 0x203C || cp == 0x2049 || cp == 0x2122 || cp == 0x2139 ||
    cp == 0x24C2 || cp == 0x3030 || cp == 0x303D || cp == 0x3297 || cp == 0x3299

private fun emojiModifier(cp: Int) = cp in 0x1F3FB..0x1F3FF

/** The last emoji typed (with its skin tone / joined parts), or null: typing 🎂 after 🐶 picks 🎂. */
fun lastEmoji(text: String): String? {
  val cps = text.codePoints().toArray()
  var last: String? = null
  var i = 0
  while (i < cps.size) {
    if (!pictographic(cps[i])) { i++; continue }
    val start = i++
    while (i < cps.size) {
      i += when {
        cps[i] == 0xFE0F || emojiModifier(cps[i]) -> 1
        cps[i] == 0x200D && i + 1 < cps.size && pictographic(cps[i + 1]) -> 2
        else -> break
      }
    }
    last = String(cps, start, i - start)
  }
  return last
}

/** One icon tile in the pickers: tinted in the category colour when picked. */
@Composable
private fun IconChoice(icon: String, label: String?, active: Boolean, color: Color, muted: Color, onPress: () -> Unit, modifier: Modifier) {
  val shape = RoundedCornerShape(12.dp)
  Box(
    modifier.pressable(0.9f, label = label ?: icon, role = Role.RadioButton, selected = active, onPress = onPress).height(44.dp).clip(shape)
      .background(if (active) color.copy(alpha = 0x22 / 255f) else theme.fill).border(1.5.dp, if (active) color else Color.Transparent, shape),
    Alignment.Center,
  ) { Icon(icon, 24, if (active) color else muted) }
}

private val KINDS = listOf(Choice("expense", "Expense"), Choice("income", "Income"))

/** kind: "expense" | "income"; icon: any icon name ("ms:…", "emoji:…"); color: "#hex". */
data class CategoryDraft(val name: String, val kind: String, val icon: String, val color: String)

/**
 * The body of a category form: live preview, name, expense/income, icon grid and colour swatches.
 * Shared by the full-page Category form and the "new category" sheet, so the two never drift apart.
 * `error` shows under the name (a duplicate, say), with an optional action next to it.
 * Emits its blocks straight into the caller's column.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CategoryFields(value: CategoryDraft, onChange: (CategoryDraft) -> Unit, autoFocus: Boolean = false, error: String? = null, errorAction: (@Composable () -> Unit)? = null) {
  val muted = theme.fgMuted
  var iconQuery by rememberSaveable { mutableStateOf("") }
  val found = findSymbols(iconQuery)
  val (name, kind, icon, color) = value
  val tint = hex(color)
  val set = { next: CategoryDraft -> onChange(next) }
  val pick = { next: CategoryDraft ->
    haptic.selection()
    set(next)
  }

  // Live preview, lit in its colour: changes as the name, icon and colour do.
  Box(
    Modifier.fillMaxWidth().glow(tint, hero = true).padding(vertical = 24.dp),
    Alignment.Center,
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      GlowOrb(icon, tint)
      Text(name.trim().ifEmpty { "Category name" }, variant = Variant.Heading, tone = if (name.trim().isNotEmpty()) Tone.Default else Tone.Subtle, maxLines = 1)
      Text(if (kind == "income") "INCOME" else "EXPENSE", variant = Variant.Eyebrow, color = tint)
    }
  }

  FormSection {
    Field("Name", name, { set(value.copy(name = it)) }, placeholder = if (kind == "income") "Side income" else "Pets", autoFocus = autoFocus, error = error)
    errorAction?.invoke()
    SegmentedControl(KINDS, kind, { set(value.copy(kind = it)) })
  }

  FormSection(title = "Colour") {
    FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Arrangement.spacedBy(12.dp), maxItemsInEachRow = 6) {
      for (c in CATEGORY_COLORS) {
        val active = c == color
        val swatch = hex(c)
        Box(
          Modifier.fillMaxWidth(0.15f).pressable(0.88f, label = "Colour $c", role = Role.RadioButton, selected = active) { pick(value.copy(color = c)) }.height(44.dp),
          Alignment.Center,
        ) {
          // Selected: a ring in the colour around a gap, so the swatch itself stays readable.
          Box(Modifier.size(40.dp).border(2.dp, if (active) swatch else Color.Transparent, CircleShape), Alignment.Center) {
            Box(Modifier.size(28.dp).background(swatch, CircleShape), Alignment.Center) {
              if (active) Icon("check", 14, Color.White, 2.6f)
            }
          }
        }
      }
    }
  }

  FormSection(title = "Icon") {
    // One set, Material Symbols (4,000): popular money icons first, the best matches as you type.
    SearchBox(iconQuery, { iconQuery = it }, "Search ${String.format(Locale.ENGLISH, "%,d", SYMBOL_COUNT())} icons")
    BoxWithConstraints(Modifier.fillMaxWidth()) {
      // Six to a row (15% + 2% gaps): the gap takes what the rounded tile widths leave, so pixel rounding can't push the sixth down.
      val w = constraints.maxWidth
      val gap = with(LocalDensity.current) { ((w - 6 * (w * 0.15f).roundToInt()) / 5).coerceAtLeast(0).toDp() }
      FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(gap), Arrangement.spacedBy(8.dp)) {
        for (s in found) {
          val id = "ms:${s.name}"
          IconChoice(id, s.label, id == icon, tint, muted, { pick(value.copy(icon = id)) }, Modifier.fillMaxWidth(0.15f))
        }
      }
    }
    if (iconQuery.trim().isNotEmpty() && found.isEmpty()) Text("No icon matches “${iconQuery.trim()}”. Try another word, or use an emoji.", variant = Variant.Small)

    Field(
      "Or an emoji", if (icon.startsWith("emoji:")) icon.substring(6) else "",
      { t -> lastEmoji(t)?.let { pick(value.copy(icon = "emoji:$it")) } },
      placeholder = "🐶 🎂 🏏", hint = "Type or paste one from your keyboard.",
    )
  }
}
