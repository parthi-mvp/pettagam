package com.pettagam.app.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pettagam.app.App
import com.pettagam.app.components.AccountPicker
import com.pettagam.app.db.Account
import com.pettagam.app.db.EntryInput
import com.pettagam.app.db.Investment
import com.pettagam.app.db.InvestmentEntry
import com.pettagam.app.db.deleteEntry
import com.pettagam.app.db.saveEntry
import com.pettagam.app.lib.Holding
import com.pettagam.app.lib.UNIT_KINDS
import com.pettagam.app.lib.defaultInflowKind
import com.pettagam.app.lib.haptic
import com.pettagam.app.lib.kindsOf
import com.pettagam.app.lib.money
import com.pettagam.app.lib.parseDate
import com.pettagam.app.lib.parseDetails
import com.pettagam.app.lib.purityFactor
import com.pettagam.app.lib.toFixed
import com.pettagam.app.lib.toInputDate
import com.pettagam.app.lib.usesGrams
import com.pettagam.app.lib.usesUnits
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.Chips
import com.pettagam.app.ui.Choice
import com.pettagam.app.ui.DateField
import com.pettagam.app.ui.DialogButton
import com.pettagam.app.ui.Field
import com.pettagam.app.ui.SegmentedControl
import com.pettagam.app.ui.Sheet
import com.pettagam.app.ui.SheetRef
import com.pettagam.app.ui.SwitchRow
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.dialog
import com.pettagam.app.ui.toast
import kotlinx.coroutines.launch
import kotlin.math.floor
import kotlin.math.roundToLong

// What the investment page opens to change something: an entry (new, or the one tapped), and today's value.

internal val MONEY_IN = listOf("buy", "contribution")

/** JS `Number(s.replace(/,/g, ''))` for a non-blank field (NaN for junk), null when blank. */
private fun num(s: String): Double? = if (s.isBlank()) null else s.replace(",", "").trim().toDoubleOrNull() ?: Double.NaN
private fun good(n: Double?) = n != null && n > 0 && n < 1e12 // false for NaN too
/** JS String(n). */
internal fun plainNumber(n: Double) = java.math.BigDecimal.valueOf(n).stripTrailingZeros().toPlainString()
/** JS `+n.toFixed(4)`. */
internal fun fix4(n: Double) = plainNumber(toFixed(n, 4).toDouble())

@Composable
private fun Problem(text: String?) {
  if (text != null) Text(text, Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Assertive }, Variant.Small, weight = 500, tone = Tone.Danger)
}

/** Add an entry, or change or delete `editing`. */
@Composable
internal fun EntrySheet(ref: SheetRef, inv: Investment, h: Holding, editing: InvestmentEntry?, accounts: List<Account>) {
  val unitType = usesUnits(inv.type)
  val grams = usesGrams(inv.type)
  // Fresh each time it opens, filled from the entry being changed.
  var kind by remember(ref.visible, editing?.id) { mutableStateOf(editing?.kind ?: defaultInflowKind(inv.type)) }
  var amount by remember(ref.visible, editing?.id) { mutableStateOf(editing?.amount?.takeIf { it > 0 }?.let(::plainNumber) ?: "") }
  var units by remember(ref.visible, editing?.id) { mutableStateOf(editing?.units?.takeIf { it > 0 }?.let(::plainNumber) ?: "") }
  var date by remember(ref.visible, editing?.id) { mutableStateOf(toInputDate(editing?.date ?: System.currentTimeMillis())) }
  var linked by remember(ref.visible, editing?.id) { mutableStateOf(!editing?.accountId.isNullOrEmpty()) }
  var accountId by remember(ref.visible, editing?.id) { mutableStateOf(editing?.accountId?.ifEmpty { null }) }
  var busy by remember(ref.visible) { mutableStateOf(false) }
  var problem by remember(ref.visible) { mutableStateOf<String?>(null) }

  val adjusts = kind in UNIT_KINDS
  val moneyIn = kind in MONEY_IN
  val withUnits = unitType && (moneyIn || kind == "sell" || kind == "payout" || adjusts)

  fun submit() {
    if (busy) return
    val amt = if (adjusts) 0.0 else num(amount)
    val u = if (withUnits) num(units) else null
    val day = parseDate(date)
    val held = (h.units ?: 0.0) > 0
    problem = when {
      adjusts && !good(u) -> if (kind == "split") "Enter how many new shares each old one became." else "Enter how many units."
      adjusts && !held && editing == null -> "Add what you bought first, with its units."
      !adjusts && !good(amt) -> "Enter the amount."
      u != null && !good(u) -> "${if (grams) "Grams" else "Units"} should be a positive number."
      day == null -> "Pick a date."
      withUnits && kind == "sell" && held && u == null -> "Enter how many ${if (grams) "grams" else "units"} you sold, to work out the profit."
      linked && !adjusts && accountId == null -> if (moneyIn) "Pick the account you paid from." else "Pick the account it went into."
      else -> null
    }
    if (problem != null) { haptic.error(); return }
    busy = true
    App.scope.launch {
      try {
        val account = if (linked && !adjusts) accountId else null
        saveEntry(App.db, inv, EntryInput(id = editing?.id, kind = kind, date = day!!, amount = amt!!, units = u, note = editing?.note, accountId = account))
        haptic.success()
        toast.success(if (editing != null) "Entry updated" else "Entry added", accounts.find { it.id == account }?.let { "Also recorded in ${it.name}" })
        ref.dismiss()
      } catch (e: Exception) {
        haptic.error()
        problem = "Couldn’t save it: ${e.message ?: e.javaClass.simpleName}"
        busy = false // only here: a second tap while the sheet closes mustn't save twice
      }
    }
  }

  fun remove(e: InvestmentEntry) = dialog(
    "Delete entry?", if (e.txnId != null) "Its entry in your account goes too (an imported bank SMS stays, as a normal transaction)." else null,
    listOf(DialogButton("Cancel", "cancel"), DialogButton("Delete", "destructive") { App.scope.launch { deleteEntry(App.db, e); ref.dismiss() } }),
  )

  Sheet(ref, if (editing != null) "Edit entry" else "Add entry", scrollable = true, full = true, footer = {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
      if (editing != null) Button("Delete", { remove(editing) }, Modifier.weight(1f), ButtonVariant.Danger, enabled = !busy)
      Button(if (editing != null) "Save changes" else "Add entry", { submit() }, Modifier.weight(if (editing != null) 1.6f else 1f), loading = busy)
    }
  }) {
    Chips(kindsOf(inv.type), kind, { kind = it; problem = null })
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      if (!adjusts) Field("Amount", amount, { amount = it; problem = null }, Modifier.weight(1f), prefix = "₹", keyboard = KeyboardType.Decimal, placeholder = "0")
      if (withUnits) Field(
        when (kind) { "bonus" -> "Free shares received"; "split" -> "New shares for each old one"; "charge" -> "Units cut"; else -> if (grams) "Grams" else "Units" },
        units, { units = it; problem = null }, Modifier.weight(1f), keyboard = KeyboardType.Decimal, placeholder = "0",
        hint = if (kind == "split") "For a 1:5 split (₹10 face value to ₹2), enter 5. What you paid stays the same." else if (kind == "payout" && inv.type != "reit" && inv.type != "invit") "Leave empty if all of it was paid out." else null,
      )
    }
    DateField("Date", date, { date = it })
    if (!adjusts) {
      SwitchRow(if (moneyIn) "Paid from one of my accounts" else "Received in one of my accounts", linked, { linked = it; problem = null }, description = "Records it there too, so that balance is right. Not counted as spending.")
      if (linked) AccountPicker(if (moneyIn) "Paid from" else "Received in", accounts, accountId, { accountId = it; problem = null })
    }
    Problem(problem)
  }
}

/** What it's worth today: the whole, or per unit; for 22K gold the 24K price everyone quotes. */
@Composable
internal fun ValueSheet(ref: SheetRef, inv: Investment, h: Holding) {
  var value by remember(ref.visible) { mutableStateOf("") }
  var per by remember { mutableStateOf("unit") }
  var problem by remember(ref.visible) { mutableStateOf<String?>(null) }
  val held = h.units?.takeIf { it > 0 && usesUnits(inv.type) }
  val perUnit = held != null && per == "unit"
  val purity = parseDetails(inv).purity
  val pure = purityFactor(purity) // a 22K gram is worth 22/24 of the 24K price
  val word = if (usesGrams(inv.type)) "gram" else "unit"
  val n = num(value)
  val total = if (n == null) null else if (perUnit) n * pure * held!! else n

  fun submit() {
    if (!good(total)) { problem = if (perUnit) "Enter the price per $word." else "Enter the value."; haptic.error(); return }
    App.scope.launch {
      saveEntry(App.db, inv, EntryInput(kind = "valuation", date = System.currentTimeMillis(), amount = total!!, units = held, note = null, accountId = null))
      haptic.success()
      toast.success("Value updated", money(total))
      ref.dismiss()
    }
  }

  Sheet(
    ref, if (h.basis == "rate") "Correct the value" else "Update the value", if (h.basis == "rate") "It grows on its own at the rate. Enter the figure from a statement if it differs." else null,
    scrollable = true, full = true, footer = { Button("Save value", { submit() }, fullWidth = true) },
  ) {
    if (held != null) SegmentedControl(listOf(Choice("unit", "Price per $word"), Choice("total", "Total value")), per, { per = it; value = ""; problem = null })
    Field(
      if (perUnit && pure < 1) "${if (inv.type == "silver") "999 silver" else "24K"} price per gram today" else if (perUnit) "Price per $word today" else "Value today",
      value, { value = it; problem = null }, prefix = "₹", keyboard = KeyboardType.Decimal, autoFocus = true,
      placeholder = if (perUnit && (h.price ?: 0.0) > 0) toFixed(h.price!! / pure, 2) else floor(h.value + 0.5).roundToLong().toString(),
      hint = if (perUnit && good(total)) "= ${money(total!!, true)} for ${fix4(held!!)} ${if (word == "gram") "g" else "units"}${if (pure < 1) " of $purity" else ""}" else null,
    )
    Problem(problem)
  }
}
