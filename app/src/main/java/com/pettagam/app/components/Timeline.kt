package com.pettagam.app.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.pettagam.app.lib.MONTHS_SHORT
import com.pettagam.app.theme.FontFigures
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Size
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.pressable
import java.util.Calendar

/** Something with a day to it: a bill, an EMI, a deposit maturing. `on`: the day, if known. */
class DueTile(val name: String, val amount: String, val detail: String, val on: Long?, val onPress: () -> Unit)

private fun countdown(on: Long): String {
  val today = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
  val days = Math.round((on - today) / 86_400_000.0).toInt()
  return if (days <= 0) "today" else if (days == 1) "tomorrow" else "in $days days"
}

/** A stop on the timeline: the date, a node on the rail, then what is due. */
@Composable
fun DueRow(t: DueTile, first: Boolean, last: Boolean) {
  val c = theme
  val soon = t.on != null && t.on - System.currentTimeMillis() < 3 * 86_400_000L
  val ink = if (soon) c.warning else c.primary
  Row(Modifier.fillMaxWidth().pressable(0.985f, onPress = t.onPress).height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Column(Modifier.width(34.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      val d = t.on?.let { Calendar.getInstance().apply { timeInMillis = it } }
      Text(d?.get(Calendar.DAY_OF_MONTH)?.toString() ?: "–", weight = 600, px = 20, line = 22, family = FontFigures)
      if (d != null) Text(MONTHS_SHORT[d.get(Calendar.MONTH)], variant = Variant.Caption)
    }
    Canvas(Modifier.width(11.dp).fillMaxHeight()) {
      val w = 2.dp.toPx()
      if (!first) drawLine(c.line, Offset(center.x, 0f), center, w)
      if (!last) drawLine(c.line, center, Offset(center.x, size.height), w)
      drawCircle(c.surface, 7.dp.toPx())
      drawCircle(ink, 4.5.dp.toPx(), style = Stroke(w))
    }
    Column(Modifier.weight(1f).padding(vertical = 12.dp), Arrangement.spacedBy(2.dp)) {
      Text(t.name, weight = 500, size = Size.Lg, maxLines = 1)
      Text(t.detail, variant = Variant.Small, maxLines = 1, tabular = true)
    }
    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(t.amount, weight = 600, size = Size.Xl, family = FontFigures, maxLines = 1)
      if (t.on != null) Text(countdown(t.on), variant = Variant.Caption, color = if (soon) c.warning else null)
    }
  }
}
