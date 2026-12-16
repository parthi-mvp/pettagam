package com.pettagam.app.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.pettagam.app.lib.haptic
import com.pettagam.app.theme.FONTS
import com.pettagam.app.theme.PALETTES
import com.pettagam.app.theme.TEXT_SCALES
import com.pettagam.app.theme.ThemePreference
import com.pettagam.app.theme.hex
import com.pettagam.app.theme.paletteById
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.RadiusInput
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.TileGrid
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.pressable
import kotlin.math.roundToInt

private val TILE = RoundedCornerShape(14.dp)

/** A picker tile: press, radio semantics, and the 1.5dp ring (primary when picked). */
private fun Modifier.tile(active: Boolean, label: String, onPress: () -> Unit) = this
  .pressable(0.96f, label = label, role = Role.RadioButton, selected = active) {
    if (active) return@pressable
    haptic.selection()
    onPress()
  }

/** The ring + check every picked tile shares. */
@Composable
private fun BoxScope.Check(show: Boolean) {
  if (!show) return
  Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(20.dp).background(theme.primary, CircleShape), Alignment.Center) {
    Icon("check", 12, theme.onPrimary, 3f)
  }
}

@Composable
private fun Modifier.ring(active: Boolean, soft: Boolean): Modifier {
  val c = theme
  return clip(TILE).let { if (active && soft) it.background(c.primarySoft) else it }.border(1.5.dp, if (active) c.primary else c.line, TILE)
}

/** Colour theme tiles, three to a row: each previews its own hero panel, accent stripe and button in the current mode. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ThemePicker() {
  val dark = theme.dark
  TileGrid(0.315f) {
    for (p in PALETTES) {
      val c = if (dark) p.dark else p.light
      val active = p.id == ThemePreference.palette
      // RN rows stretch: every tile in a row as tall as the tallest description.
      Box(Modifier.fillMaxWidth(0.315f).tile(active, "${p.name}: ${p.description}") { ThemePreference.choosePalette(p.id) }.ring(active, false)) {
        Column(Modifier.fillMaxWidth().padding(6.dp), Arrangement.spacedBy(6.dp)) {
          Column(
            Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(10.dp)).background(hex(c.getValue("hero"))).padding(8.dp),
            Arrangement.SpaceBetween,
          ) {
            Box(Modifier.size(24.dp, 4.dp).background(hex(c.getValue("brass")), CircleShape))
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
              Box(Modifier.size(32.dp, 10.dp).alpha(0.5f).background(hex(c.getValue("on-hero-soft")), CircleShape))
              Box(Modifier.size(16.dp).background(hex(c.getValue("primary")), CircleShape))
            }
          }
          Column(Modifier.padding(start = 2.dp, end = 2.dp, bottom = 2.dp)) {
            Text(p.name, variant = Variant.Label, tone = Tone.Default, maxLines = 1)
            Text(p.description, variant = Variant.Caption, maxLines = 2)
          }
        }
        Check(active)
      }
    }
  }
}

/** A tiny screen in one mode: canvas, a hero bar, a card with two lines and a button dot. */
@Composable
private fun MiniScreen(c: Map<String, String>, surface: String, modifier: Modifier) {
  Column(modifier.background(hex(c.getValue("canvas"))).padding(6.dp), Arrangement.spacedBy(4.dp)) {
    Box(Modifier.fillMaxWidth().height(14.dp).background(hex(c.getValue("hero")), RoundedCornerShape(4.dp)))
    Column(Modifier.fillMaxWidth().weight(1f).background(hex(surface), RoundedCornerShape(5.dp)).padding(6.dp), Arrangement.SpaceBetween) {
      Box(Modifier.fillMaxWidth(0.75f).height(4.dp).alpha(0.7f).background(hex(c.getValue("fg")), CircleShape))
      Box(Modifier.fillMaxWidth(0.5f).height(4.dp).alpha(0.5f).background(hex(c.getValue("fg-muted")), CircleShape))
      Box(Modifier.align(Alignment.End).size(8.dp).background(hex(c.getValue("primary")), CircleShape))
    }
  }
}

private class Mode(val value: String, val label: String, val icon: String)

private val MODES = listOf(Mode("light", "Light", "sun"), Mode("dark", "Dark", "moon"), Mode("system", "System", "phone"))

/** Light / Dark / System (follows the phone) as three preview tiles in the current palette; System is half of each. */
@Composable
fun ModePicker() {
  val p = paletteById(ThemePreference.palette)
  val fg = theme.fg
  val muted = theme.fgMuted
  // Light palettes leave surface to the base tokens (white); dark ones set it.
  val lightSurface = p.light["surface"] ?: "#ffffff"
  val darkSurface = p.dark["surface"] ?: "#131e1c"
  Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
    for (m in MODES) {
      val active = m.value == ThemePreference.preference
      Box(Modifier.weight(1f).tile(active, m.label) { ThemePreference.choosePreference(m.value) }.ring(active, true)) {
        Column(Modifier.fillMaxWidth().padding(6.dp), Arrangement.spacedBy(8.dp)) {
          val shape = RoundedCornerShape(10.dp)
          Row(Modifier.fillMaxWidth().height(80.dp).clip(shape).border(1.dp, theme.line, shape)) {
            if (m.value != "dark") MiniScreen(p.light, lightSurface, Modifier.weight(1f).height(80.dp))
            if (m.value != "light") MiniScreen(p.dark, darkSurface, Modifier.weight(1f).height(80.dp))
          }
          Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
            Icon(m.icon, 14, if (active) fg else muted, 2.2f)
            Text(m.label, variant = Variant.Small, weight = if (active) 600 else 500, tone = if (active) Tone.Default else Tone.Muted, maxLines = 1)
          }
        }
        Check(active)
      }
    }
  }
}

/** Font tiles, two to a row: "Aa" drawn in the font itself, then its name and character. Fonts are bundled, so every preview is ready at once. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FontPicker() {
  val fg = theme.fg
  FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    for (f in FONTS) {
      val active = f.id == ThemePreference.font
      Box(Modifier.fillMaxWidth(0.485f).tile(active, "${f.name}: ${f.description}") { ThemePreference.chooseFont(f.id) }.ring(active, true)) {
        Row(Modifier.fillMaxWidth().padding(10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
          // Raw sizes on purpose: each tile previews its own face, whatever font and size are picked.
          Text("Aa", weight = 600, px = 26, line = 32, color = fg, family = f.family)
          Column(Modifier.weight(1f)) {
            Text(f.name, weight = 600, px = 15, line = 20, color = fg, family = f.family, maxLines = 1)
            Text(f.description, variant = Variant.Caption, maxLines = 1)
          }
        }
        Check(active)
      }
    }
  }
}

/** Text size: four "A"s that grow left to right, then a live sample line in the chosen size. */
@Composable
fun TextSizePicker() {
  val fg = theme.fg
  val muted = theme.fgMuted
  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
      for (s in TEXT_SCALES) {
        val active = s.id == ThemePreference.textScale
        Column(
          Modifier.weight(1f).tile(active, "Text size ${s.label}") { ThemePreference.chooseTextScale(s.id) }.ring(active, true).height(80.dp).padding(bottom = 8.dp),
          Arrangement.spacedBy(4.dp, Alignment.Bottom), Alignment.CenterHorizontally,
        ) {
          Text("A", weight = 600, px = (20 * s.scale).roundToInt(), line = (26 * s.scale).roundToInt(), color = if (active) fg else muted)
          Text(s.label, variant = Variant.Caption, weight = if (active) 600 else 400, tone = if (active) Tone.Default else Tone.Muted, maxLines = 1)
        }
      }
    }
    Column(Modifier.fillMaxWidth().background(theme.fill, RadiusInput).padding(12.dp), Arrangement.spacedBy(2.dp)) {
      Text("Swiggy · Food & Dining", weight = 500)
      Text("Today, 1:24 pm · HDFC ••4521 · ₹450 spent", variant = Variant.Small)
    }
  }
}
