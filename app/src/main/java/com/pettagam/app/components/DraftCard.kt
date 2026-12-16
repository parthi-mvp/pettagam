package com.pettagam.app.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pettagam.app.ai.EntryDraft
import com.pettagam.app.ai.route
import com.pettagam.app.lib.dayLabel
import com.pettagam.app.lib.enIN
import com.pettagam.app.lib.moneyExact
import com.pettagam.app.theme.FontFigures
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.glass
import com.pettagam.app.ui.tap

private val TITLES = mapOf(
  "expense" to "New expense", "income" to "New income", "transfer" to "New transfer", "buy" to "Buy", "contribution" to "Installment / SIP", "sell" to "Sell / Redeem",
  "payout" to "Maturity / payout", "dividend" to "Dividend", "interest" to "Interest",
)

/** An entry the assistant prepared: check it, then Save. Nothing is written before that. `onEdit` null = no form to open. */
@Composable
fun DraftCard(d: EntryDraft, onSave: () -> Unit, onUndo: () -> Unit, onEdit: (() -> Unit)?) {
  val done = d.status == "saved"
  val (from, to) = d.route
  Column(Modifier.fillMaxWidth().alpha(if (d.open || done || d.status == "saving") 1f else 0.55f).animateContentSize().glass(24.dp, 0.7f).padding(16.dp), Arrangement.spacedBy(14.dp)) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
      Text(TITLES[d.type] ?: "New entry", Modifier.weight(1f), Variant.Eyebrow, maxLines = 1)
      Icon("calendar", 13, theme.fgSubtle)
      Text(dayLabel(d.date), variant = Variant.Caption)
    }
    Text(moneyExact(d.amount), Modifier.fillMaxWidth(), weight = 600, px = 38, line = 44, letterSpacing = -1.2, family = FontFigures, fit = true)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
      Place("From", from ?: if (d.type == "income") "Not named" else "No account", Modifier.weight(1f))
      Box(Modifier.size(30.dp).background(theme.primarySoft, CircleShape), Alignment.Center) { Icon("arrowRight", 15, theme.primary, 2.2f) }
      Place("To", to ?: if (d.type == "expense") "Not named" else "No account", Modifier.weight(1f))
    }
    val extra = listOfNotNull(d.categoryName, d.units?.let { "${enIN(it)} units" }, d.note)
    if (extra.isNotEmpty()) Text(extra.joinToString(" · "), variant = Variant.Small, maxLines = 3)
    if (d.investmentId != null && d.accountId == null) Text("No account picked, so your bank balance won’t change. Say which account to include it.", variant = Variant.Small, tone = Tone.Muted)
    if (d.duplicate && d.open) Row(
      Modifier.fillMaxWidth().background(theme.warningSoft, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
      Icon("alert", 16, theme.warningFg, 2.2f)
      Text("You already have an entry of this amount around that day.", Modifier.weight(1f), Variant.Small, color = theme.warningFg)
    }
    when (d.status) {
      "new", "saving" -> Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        if (onEdit != null) Button("Edit", onEdit, Modifier.weight(1f), ButtonVariant.Secondary, enabled = d.open)
        Button("Save", onSave, Modifier.weight(if (onEdit != null) 1.6f else 1f), icon = "check", loading = d.status == "saving")
      }
      "saved" -> Row(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Box(Modifier.size(22.dp).background(theme.success, CircleShape), Alignment.Center) { Icon("check", 13, theme.surface, 2.8f) }
        Text("Saved", Modifier.weight(1f), weight = 600, tone = Tone.Success)
        Text("Undo", Modifier.tap("Undo: remove this entry", onPress = onUndo).padding(8.dp), Variant.Label, tone = Tone.Primary)
      }
      else -> Text(when (d.status) { "undone" -> "Removed"; "edited" -> "Opened in the form"; else -> "Corrected below" }, variant = Variant.Small)
    }
  }
}

@Composable
private fun Place(label: String, name: String, modifier: Modifier) = Column(modifier.background(theme.fill, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 10.dp), Arrangement.spacedBy(2.dp)) {
  Text(label, variant = Variant.Caption)
  Text(name, weight = 500, maxLines = 2)
}
