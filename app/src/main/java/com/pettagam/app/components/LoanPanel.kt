package com.pettagam.app.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pettagam.app.lib.money
import com.pettagam.app.lib.payoff
import com.pettagam.app.lib.prepaySavings
import com.pettagam.app.ui.Card
import com.pettagam.app.ui.Field
import com.pettagam.app.ui.Stat
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// en-IN short months: "Sept", not "Sep".
private fun monthYear(t: Long) = SimpleDateFormat("MMM yyyy", Locale.ENGLISH).format(Date(t)).replace("Sep ", "Sept ")

private fun span(months: Int): String {
  val y = months / 12
  val m = months % 12
  return listOf(if (y != 0) "$y yr" else "", if (m != 0) "$m mo" else "").filter { it.isNotEmpty() }.joinToString(" ").ifEmpty { "0 mo" }
}

/** From today's outstanding, the rate and the EMI: when the loan ends, interest still to pay, and what a prepayment saves. */
@Composable
fun LoanPanel(outstanding: Double, rate: Double, emi: Double) {
  var lump by rememberSaveable { mutableStateOf("") }
  val p = payoff(outstanding, rate, emi)
  // JS Number(): "" is 0, junk is NaN.
  val extra = lump.replace(",", "").trim().let { if (it.isEmpty()) 0.0 else it.toDoubleOrNull() ?: Double.NaN }
  val saved = if (p != null && extra > 0) prepaySavings(outstanding, rate, emi, minOf(extra, outstanding)) else null

  if (p == null) {
    Card {
      Text(
        "An EMI of ${money(emi)} doesn’t cover the interest (${money(outstanding * rate / 1200)} a month), so this loan never ends. Check the EMI and rate.",
        variant = Variant.Small, tone = Tone.Danger,
      )
    }
    return
  }
  Card(gap = 12.dp) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      Stat("Paid off", if (p.months != 0) monthYear(p.endsOn) else "Done", Modifier.weight(1f))
      Stat("Time left", span(p.months), Modifier.weight(1f))
    }
    Stat("Interest still to pay", money(p.interest))
    Field("If you prepay", lump, { lump = it }, prefix = "₹", keyboard = KeyboardType.Decimal, placeholder = "e.g. 100000")
    if (saved != null) {
      Text(
        if (saved.months > 0) "Same EMI, ends ${span(saved.months)} sooner and saves ${money(saved.interest)} in interest."
        else "Too small to change the end date this way.",
        variant = Variant.Small, tabular = true,
      )
    } else {
      Text("Keeping the EMI the same after a prepayment saves the most interest.", variant = Variant.Small)
    }
  }
}
