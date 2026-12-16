package com.pettagam.app.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pettagam.app.App
import com.pettagam.app.components.AccountPicker
import com.pettagam.app.db.Goal
import com.pettagam.app.db.getGoal
import com.pettagam.app.db.isLiability
import com.pettagam.app.db.listAccounts
import com.pettagam.app.db.save
import com.pettagam.app.db.softDelete
import com.pettagam.app.db.useLiveQuery
import com.pettagam.app.lib.parseDate
import com.pettagam.app.lib.toInputDate
import com.pettagam.app.nav.Params
import com.pettagam.app.nav.StackOptions
import com.pettagam.app.nav.router
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.ui.DateField
import com.pettagam.app.ui.DialogButton
import com.pettagam.app.ui.Field
import com.pettagam.app.ui.FormSection
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.SwitchRow
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.dialog
import com.pettagam.app.ui.tap
import kotlinx.coroutines.launch
import kotlin.math.abs

/** JS `Number(s.replace(/,/g, ''))` for a non-blank field (NaN for junk), null when blank. */
private fun num(s: String): Double? = if (s.isBlank()) null else s.replace(",", "").trim().toDoubleOrNull() ?: Double.NaN

/** JS String(n): no ".0" on whole numbers. */
private fun str(n: Double) = java.math.BigDecimal.valueOf(n).stripTrailingZeros().toPlainString()

@Composable
fun GoalFormScreen(p: Params) {
  val id = p["id"]
  val accounts = useLiveQuery(listOf("accounts")) { d -> listAccounts(d) }.data
  var name by rememberSaveable { mutableStateOf(p["name"]?.ifEmpty { null } ?: "") }
  var target by rememberSaveable { mutableStateOf(p["target"]?.ifEmpty { null } ?: "") }
  var date by rememberSaveable { mutableStateOf(p["date"]?.ifEmpty { null } ?: "") }
  var linked by rememberSaveable { mutableStateOf(!p["accountId"].isNullOrEmpty()) }
  var accountId by rememberSaveable { mutableStateOf(p["accountId"]?.ifEmpty { null }) }
  var saved by rememberSaveable { mutableStateOf(p["saved"]?.ifEmpty { null } ?: "") }
  var add by rememberSaveable { mutableStateOf("") }
  var notes by rememberSaveable { mutableStateOf(p["notes"]?.ifEmpty { null } ?: "") }
  var loaded by rememberSaveable { mutableStateOf(false) }
  // One save per visit: a double tap must not add the row twice or go back two screens.
  var saving by remember { mutableStateOf(false) }

  LaunchedEffect(id) {
    if (id == null || loaded) return@LaunchedEffect
    App.dbReady.await()
    val g = getGoal(App.db, id) ?: return@LaunchedEffect
    name = g.name
    target = str(g.target)
    date = if (g.targetDate != null) toInputDate(g.targetDate) else ""
    linked = g.accountId != null
    accountId = g.accountId
    saved = if (g.saved != 0.0) str(g.saved) else ""
    notes = g.notes ?: ""
    loaded = true
  }

  fun onSave() {
    if (saving) return
    if (name.isBlank()) return dialog("Name the goal", "e.g. \"Goa trip\" or \"Emergency fund\"")
    val t = num(target)
    if (!(t != null && t > 0 && t < 1e12)) return dialog("Enter the amount you want to save")
    val whenMs = if (date.isNotEmpty()) parseDate(date) else null
    if (date.isNotEmpty() && whenMs == null) return dialog("Pick a valid date")
    if (linked && accountId == null) return dialog("Pick the account you save in")
    val s = (num(saved) ?: 0.0) + (num(add) ?: 0.0)
    if (!(abs(s) < 1e12)) return dialog("Enter amounts as plain numbers")
    saving = true
    App.scope.launch {
      save(
        App.db,
        Goal(
          id = id ?: "", name = name.trim(), target = t, targetDate = whenMs, accountId = if (linked) accountId else null,
          saved = if (linked) 0.0 else s, notes = notes.trim().ifEmpty { null },
        ),
      )
      router.back()
    }
  }

  fun onDelete() = dialog(
    "Delete goal?", "Your accounts and entries stay as they are.",
    listOf(
      DialogButton("Cancel", "cancel"),
      DialogButton("Delete", "destructive") {
        App.scope.launch {
          softDelete(App.db, "goals", id!!)
          router.back()
        }
      },
    ),
  )

  Screen(footer = { Button(if (id != null) "Save changes" else "Add goal", { onSave() }, size = ButtonSize.Lg, fullWidth = true) }) {
    StackOptions(title = if (id != null) "Edit goal" else "New goal")
    FormSection {
      Field("Goal", name, { name = it }, placeholder = "Goa trip")
      Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Field("Amount", target, { target = it }, Modifier.weight(1f), prefix = "₹", keyboard = KeyboardType.Decimal, placeholder = "40000")
        DateField("By (optional)", date, { date = it }, Modifier.weight(1f))
      }
    }

    FormSection("Progress") {
      SwitchRow(
        "Follow an account’s balance", linked, { linked = it },
        description = "Saving in a separate account or RD? Progress is its balance, updated as entries come in.",
      )
      if (linked) {
        AccountPicker("Account", (accounts ?: emptyList()).filter { !isLiability(it.type) }, accountId, { accountId = it })
      } else {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          Field("Saved so far", saved, { saved = it }, Modifier.weight(1f), prefix = "₹", keyboard = KeyboardType.Text, placeholder = "0")
          if (id != null) Field("Add now", add, { add = it }, Modifier.weight(1f), prefix = "₹", keyboard = KeyboardType.Decimal, placeholder = "5000")
        }
      }
    }

    FormSection("Notes") {
      Field("Anything to remember", notes, { notes = it }, multiline = true, placeholder = "Optional")
    }

    if (id != null) {
      Box(Modifier.fillMaxWidth().tap { onDelete() }.padding(vertical = 10.dp), Alignment.Center) {
        Text("Delete goal", variant = Variant.Label, tone = Tone.Danger)
      }
    }
  }
}
