package com.pettagam.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.Role
import com.pettagam.app.lib.haptic
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pettagam.app.theme.FontFigures
import com.pettagam.app.theme.theme

/** The tabs' surface: a flat, solid block. A plain hairline in light mode, none in dark, where the tone alone separates it. */
@Composable
fun Panel(modifier: Modifier = Modifier, gap: Dp = 0.dp, onPress: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
  val shape = RadiusPanel
  val m = (if (onPress != null) modifier.pressable(0.98f, onPress = onPress) else modifier).clip(shape).background(theme.surface)
  Column((if (theme.dark) m else m.border(1.dp, theme.line, shape)).fillMaxWidth().padding(16.dp), Arrangement.spacedBy(gap), content = content)
}

/** The one big number at the top of a tab, with a chip for its change and a word on what that is. */
@Composable
fun Headline(label: String, value: String, change: String?, good: Boolean, note: String?) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
  Text(label, variant = Variant.Eyebrow)
  Text(value, Modifier.fillMaxWidth(), weight = 600, px = 46, line = 54, letterSpacing = -1.6, family = FontFigures, fit = true)
  Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
    if (change != null) Text(
      change, Modifier.background(if (good) theme.successSoft else theme.dangerSoft, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp),
      Variant.Small, weight = 600, color = if (good) theme.successFg else theme.dangerFg,
    )
    if (note != null) Text(note, variant = Variant.Small)
  }
}

/** A small labelled figure. `dot`: its colour in a [com.pettagam.app.components.SplitBar] above. */
@Composable
fun Reading(label: String, value: String, modifier: Modifier = Modifier, color: Color? = null, dot: Color? = null) = Column(modifier, Arrangement.spacedBy(3.dp)) {
  Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
    if (dot != null) Box(Modifier.size(7.dp).background(dot, RoundedCornerShape(2.dp)))
    Text(label, variant = Variant.Caption, maxLines = 1)
  }
  Text(value, Modifier.fillMaxWidth(), Variant.Heading, weight = 600, color = color, family = FontFigures, fit = true)
}

/** Tabs as plain words with a short bar under the one in use; slides sideways when they don't fit. */
@Composable
fun TextTabs(options: List<Choice>, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) = Row(
  modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(20.dp),
) {
  for (o in options) {
    val on = o.value == value
    Column(
      Modifier.pressable(0.95f, role = Role.Tab, selected = on) { if (!on) { haptic.selection(); onChange(o.value) } }.padding(vertical = 6.dp),
      Arrangement.spacedBy(5.dp), Alignment.CenterHorizontally,
    ) {
      Text(o.label, variant = Variant.Label, weight = if (on) 600 else 500, tone = if (on) Tone.Default else Tone.Muted, maxLines = 1)
      Box(Modifier.size(16.dp, 3.dp).background(if (on) theme.primary else Color.Transparent, CircleShape))
    }
  }
}

/** The panel's plain hairline, for light mode. */
@Composable
internal fun Modifier.panelEdge() = border(1.dp, theme.line, RadiusPanel)
