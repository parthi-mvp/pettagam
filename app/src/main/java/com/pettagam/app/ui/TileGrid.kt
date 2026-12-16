package com.pettagam.app.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * RN's `flex-row flex-wrap gap-2` of `w-[23%]` tiles: every child is `fraction` of the width and as tall as the
 * tallest in its row. (FlowRow's fillMaxRowHeight measures percentage widths against what's left of the row.)
 */
@Composable
fun TileGrid(fraction: Float, modifier: Modifier = Modifier, content: @Composable () -> Unit) = Layout(content, modifier.fillMaxWidth()) { tiles, c ->
  val gap = 8.dp.roundToPx()
  val w = (c.maxWidth * fraction).roundToInt()
  val perRow = ((c.maxWidth + gap) / (w + gap)).coerceAtLeast(1)
  val rows = tiles.chunked(perRow).map { row ->
    val h = row.maxOf { it.minIntrinsicHeight(w) }
    row.map { it.measure(Constraints(w, w, h, Constraints.Infinity)) }
  }
  val heights = rows.map { r -> r.maxOf { it.height } }
  layout(c.maxWidth, heights.sum() + gap * (rows.size - 1).coerceAtLeast(0)) {
    var y = 0
    rows.forEachIndexed { i, r ->
      r.forEachIndexed { j, p -> p.placeRelative(j * (w + gap), y) }
      y += heights[i] + gap
    }
  }
}
