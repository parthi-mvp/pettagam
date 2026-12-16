package com.pettagam.app.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Tone

/** Green while on track, amber from 80%, red once over: the same three colours everywhere. state: "ok" | "near" | "over". */
@Composable
fun budgetFill(state: String): Color = when (state) { "over" -> theme.danger; "near" -> theme.warning; else -> theme.success }

val BUDGET_TEXT: Map<String, Tone> = mapOf("ok" to Tone.Success, "near" to Tone.Warning, "over" to Tone.Danger)

/** Progress toward a budget; caps at full (the overspend is said in words beside it). */
@Composable
fun BudgetBar(used: Double, state: String, thin: Boolean = false, modifier: Modifier = Modifier) {
  val u = minOf(1.0, used)
  Box(
    modifier.fillMaxWidth().height(if (thin) 4.dp else 8.dp).clip(CircleShape).background(theme.fill)
      .semantics { progressBarRangeInfo = ProgressBarRangeInfo(Math.round(u * 100).toFloat(), 0f..100f) },
  ) {
    Box(Modifier.fillMaxWidth((maxOf(2.0, u * 100) / 100).toFloat()).fillMaxHeight().background(budgetFill(state), CircleShape))
  }
}
