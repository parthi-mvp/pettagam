package com.pettagam.app.components

import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import com.pettagam.app.ai.Suggestion
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.glass
import com.pettagam.app.ui.pressable

/** Out past the page's 16dp gutters, so a sideways row runs off the edge and shows there's more. */
fun Modifier.fullBleed(gutter: Dp = 16.dp) = layout { m, c ->
  val g = gutter.roundToPx()
  val w = c.maxWidth + g * 2
  val p = m.measure(c.copy(minWidth = w, maxWidth = w))
  layout(c.maxWidth, p.height) { p.place(-g, 0) }
}

/** Questions to tap, in `rows` lines that slide sideways together. Keeps its height while the list loads. */
@Composable
fun IdeaChips(ideas: List<Suggestion>, rows: Int, onPick: (String) -> Unit) = Column(
  Modifier.fullBleed().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp).heightIn(min = (48 * rows - 8).dp), Arrangement.spacedBy(8.dp),
) {
  for (row in 0 until rows) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    ideas.filterIndexed { i, _ -> i % rows == row }.forEach { s ->
      Row(
        Modifier.pressable(0.96f, "selection") { onPick(s.question) }.glass(20.dp, 0.55f).height(40.dp).padding(start = 12.dp, end = 14.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
      ) {
        Icon(s.icon, 16, theme.primary)
        Text(s.question, variant = Variant.Muted, tone = Tone.Default, maxLines = 1)
      }
    }
  }
}
