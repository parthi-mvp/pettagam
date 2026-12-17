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
import com.pettagam.app.ai.Payment
import com.pettagam.app.ai.atMaturity
import com.pettagam.app.ai.route
import com.pettagam.app.catalog.networkById
import com.pettagam.app.db.ACCOUNT_TYPE_LABELS
import com.pettagam.app.db.INVESTMENT_TYPE_LABELS
import com.pettagam.app.db.isLiability
import com.pettagam.app.lib.EVERY_LABEL
import com.pettagam.app.lib.PAYOUTS
import com.pettagam.app.lib.dateLabel
import com.pettagam.app.lib.dayLabel
import com.pettagam.app.lib.enIN
import com.pettagam.app.lib.goalProgress
import com.pettagam.app.lib.money
import com.pettagam.app.lib.moneyExact
import com.pettagam.app.lib.scheduleOf
import com.pettagam.app.theme.FontFigures
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.IconTile
import com.pettagam.app.ui.Reading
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
fun DraftCard(d: EntryDraft, onSave: () -> Unit, onUndo: () -> Unit, onEdit: (() -> Unit)?, onOpen: (() -> Unit)? = null) {
  val done = d.status == "saved"
  val (from, to) = d.route
  Column(Modifier.fillMaxWidth().alpha(if (d.open || done || d.status == "saving") 1f else 0.55f).animateContentSize().glass(24.dp, 0.7f).padding(16.dp), Arrangement.spacedBy(14.dp)) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
      Text(recordTitle(d) ?: d.create?.let { "New ${INVESTMENT_TYPE_LABELS[it.type]}" } ?: TITLES[d.type] ?: "New entry", Modifier.weight(1f), Variant.Eyebrow, maxLines = 1)
      if (!d.isRecord) {
        Icon("calendar", 13, theme.fgSubtle)
        Text(dayLabel(d.date), variant = Variant.Caption)
      }
    }
    if (d.title != null) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
      when (d.type) {
        "account" -> BankLogo(institution = d.fields["institution"], fallback = ACCOUNT_ICON[d.fields["type"]] ?: "bank", size = 40)
        "budget" -> IconTile(if (d.categoryId == null) "pie" else categoryIcon(d.categoryName, "expense", null), size = 40)
        else -> IconTile("ms:flag", "brass", size = 40)
      }
      Text(d.title, Modifier.weight(1f), Variant.Heading, px = 18, maxLines = 2)
    }
    Text(moneyExact(d.amount), Modifier.fillMaxWidth(), weight = 600, px = 38, line = 44, letterSpacing = -1.2, family = FontFigures, fit = true)
    if (d.isRecord) {
      Text(recordCaption(d), variant = Variant.Small)
      Facts(recordFacts(d))
    } else Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
      Place("From", from ?: if (d.type == "income") "Not named" else "No account", Modifier.weight(1f))
      Box(Modifier.size(30.dp).background(theme.primarySoft, CircleShape), Alignment.Center) { Icon("arrowRight", 15, theme.primary, 2.2f) }
      Place("To", to ?: if (d.type == "expense") "Not named" else "No account", Modifier.weight(1f))
    }
    d.create?.let { c ->
      val facts = listOfNotNull(
        c.rate?.let { "Interest" to "${enIN(it, 0, 2)}% a year" }, c.maturity?.let { "Matures" to dateLabel(it) }, if (c.maturityAmount != null) "Pays at maturity" to money(c.maturityAmount) else d.atMaturity()?.let { "About, at maturity" to money(it) },
        c.payout?.takeIf { it != "cumulative" }?.let { p -> "Interest paid" to (PAYOUTS.find { it.value == p }?.label ?: p) },
        c.regular?.let { (scheduleOf(c.type)?.label ?: "Regular payment") to "${money(it)} ${EVERY_LABEL[c.every]?.lowercase() ?: ""}".trim() }, c.next?.let { "Next one" to dateLabel(it) }, c.last?.let { "Last one" to dateLabel(it) },
        c.income?.let { i -> "Pays you" to "${money(i.amount)} ${EVERY_LABEL[i.every]?.lowercase() ?: ""}".trim() }, c.income?.let { "From" to dateLabel(it.next) },
        c.purity?.let { "Purity" to it }, if (c.taxSaver) "Tax saver" to "Yes, 80C" else null,
      ) + c.info
      Facts(facts)
      Dated(c.payments, "payment", "made", false)
      Dated(c.payouts, "payout", "received", true)
    }
    val extra = listOfNotNull(d.categoryName.takeIf { !d.isRecord }, d.units?.let { "${enIN(it)} units" }, d.note)
    if (extra.isNotEmpty()) Text(extra.joinToString(" · "), variant = Variant.Small, maxLines = 3)
    if (d.missing.isNotEmpty() && d.open) Column(Modifier.fillMaxWidth().background(theme.brassSoft, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(2.dp)) {
      Text("Good to add", variant = Variant.Small, weight = 600, tone = Tone.Brass)
      Text(d.missing.joinToString(", ").replaceFirstChar { it.uppercase() } + ". Tell me, or save without it.", variant = Variant.Small)
    }
    if (d.duplicate && d.open) Row(
      Modifier.fillMaxWidth().background(theme.warningSoft, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
      Icon("alert", 16, theme.warningFg, 2.2f)
      Text(if (d.isRecord) "You already have one like this." else if (d.create != null) "You already have an investment like this one." else "You already have an entry of this amount around that day.", Modifier.weight(1f), Variant.Small, color = theme.warningFg)
    }
    when (d.status) {
      "new", "saving" -> Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        if (onEdit != null) Button("Edit", onEdit, Modifier.weight(1f), ButtonVariant.Secondary, enabled = d.open)
        Button("Save", onSave, Modifier.weight(if (onEdit != null) 1.6f else 1f), icon = "check", loading = d.status == "saving")
      }
      "saved" -> Row(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Box(Modifier.size(22.dp).background(theme.success, CircleShape), Alignment.Center) { Icon("check", 13, theme.surface, 2.8f) }
        Text("Saved", Modifier.weight(1f), weight = 600, tone = Tone.Success)
        if (onOpen != null) Text("Open", Modifier.tap(onPress = onOpen).padding(8.dp), Variant.Label, tone = Tone.Primary)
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

private fun recordTitle(d: EntryDraft): String? = when (d.type) {
  "account" -> "New ${ACCOUNT_TYPE_LABELS[d.fields["type"]] ?: "account"}"
  "budget" -> if (d.fields["was"] != null) "Change budget" else "New budget"
  "goal" -> "New goal"
  else -> null
}

/** What the big figure is. */
private fun recordCaption(d: EntryDraft): String = when (d.type) {
  "account" -> d.fields["type"].orEmpty().let { if (it == "lent") "They owe you" else (if (isLiability(it)) "Owed " else "Balance ") + if (d.fields["since"] != null) "then" else "now" }
  "budget" -> "a month" + (d.fields["was"]?.toDoubleOrNull()?.let { ", was ${money(it)}" } ?: "")
  else -> "to save" + (d.fields["by"]?.toLongOrNull()?.let { " by ${dateLabel(it)}" } ?: "")
}

private fun recordFacts(d: EntryDraft): List<Pair<String, String>> {
  val f = d.fields
  if (d.type == "goal") {
    val perMonth = if (f["by"] == null || d.accountId != null) null else goalProgress(d.amount, f["saved"]?.toDoubleOrNull() ?: 0.0, f["by"]!!.toLong()).perMonth
    return listOfNotNull(f["saved"]?.toDoubleOrNull()?.let { "Saved so far" to money(it) }, d.accountName?.let { "Saved in" to it }, perMonth?.let { "Needed a month" to money(it) })
  }
  return listOfNotNull(
    f["since"]?.toLongOrNull()?.let { "Balance as of" to dateLabel(it) }, f["last4"]?.let { "Ends in" to it }, f["card_last4"]?.let { "Debit card" to it }, f["limit"]?.toDoubleOrNull()?.let { "Credit limit" to money(it) }, f["statement_day"]?.let { "Statement day" to it },
    f["due_day"]?.let { (if (f["type"] == "loan") "EMI day" else "Pay by day") to it }, f["rate"]?.let { "Interest" to "$it% a year" }, f["emi"]?.toDoubleOrNull()?.let { "EMI" to money(it) },
    networkById(f["network"])?.let { "Network" to it.name },
  )
}

@Composable
private fun Dated(all: List<Payment>, what: String, done: String, income: Boolean) {
  if (all.isNotEmpty()) Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
    Text("${all.size} $what${if (all.size == 1) "" else "s"} $done", variant = Variant.Caption)
    for (p in all.takeLast(8).reversed()) Row(Modifier.fillMaxWidth()) {
      Text(dateLabel(p.date), Modifier.weight(1f), Variant.Small)
      Text((if (income) "+" else "") + money(p.amount, p.amount % 1 != 0.0), variant = Variant.Small, weight = 500, tone = if (income) Tone.Success else Tone.Default, tabular = true)
    }
    if (all.size > 8) Text("and ${all.size - 8} earlier", variant = Variant.Caption)
  }
}

/** Labels and values, two to a row. */
@Composable
private fun Facts(facts: List<Pair<String, String>>) {
  for (pair in facts.chunked(2)) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
    for ((label, value) in pair) Reading(label, value, Modifier.weight(1f))
    if (pair.size == 1) Box(Modifier.weight(1f))
  }
}
