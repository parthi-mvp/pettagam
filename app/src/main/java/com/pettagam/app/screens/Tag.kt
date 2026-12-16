package com.pettagam.app.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.pettagam.app.App
import com.pettagam.app.components.TxnList
import com.pettagam.app.db.listTransactions
import com.pettagam.app.db.renameTag
import com.pettagam.app.db.tagCategoryBreakdown
import com.pettagam.app.db.useLiveQuery
import com.pettagam.app.lib.cleanTag
import com.pettagam.app.lib.dateSpan
import com.pettagam.app.lib.haptic
import com.pettagam.app.lib.money
import com.pettagam.app.nav.Params
import com.pettagam.app.nav.StackOptions
import com.pettagam.app.nav.router
import com.pettagam.app.theme.hex
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.Card
import com.pettagam.app.ui.DialogButton
import com.pettagam.app.ui.Empty
import com.pettagam.app.ui.Field
import com.pettagam.app.ui.FormSection
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.SectionTitle
import com.pettagam.app.ui.ShareBar
import com.pettagam.app.ui.Stat
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.dialog
import com.pettagam.app.ui.toast
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** One tag: what it cost in total, which categories the money went to, and every entry under it. */
@Composable
fun TagScreen(p: Params) {
  val t = theme
  // The Expo app's router.setParams: a rename re-points this screen at the new name.
  var name by rememberSaveable { mutableStateOf(p["name"] ?: "") }
  var newName by rememberSaveable { mutableStateOf("") }
  val rows = useLiveQuery(listOf("transactions", "accounts", "categories"), name) { listTransactions(it, tag = name, limit = 5000) }.data
  val cats = useLiveQuery(listOf("transactions", "categories"), name) { tagCategoryBreakdown(it, name) }.data

  val all = rows ?: emptyList()
  val spent = all.filter { it.type == "expense" }.sumOf { it.amount }
  val earned = all.filter { it.type == "income" }.sumOf { it.amount }
  val maxCat = cats?.firstOrNull()?.total ?: 0.0

  fun rename() {
    val to = cleanTag(newName)
    if (to == null || to.lowercase() == name.lowercase()) return
    val from = name
    App.scope.launch {
      val n = renameTag(App.db, from, to)
      haptic.success()
      toast.success("Renamed on $n ${if (n == 1) "entry" else "entries"}")
      newName = ""
      name = to
    }
  }

  fun remove() {
    val from = name
    dialog(
      "Remove “$from”?", "The tag comes off every entry. The entries themselves stay.",
      listOf(
        DialogButton("Cancel", "cancel"),
        DialogButton("Remove", "destructive") {
          App.scope.launch {
            renameTag(App.db, from, null)
            toast.info("“$from” removed")
            router.back()
          }
        },
      ),
    )
  }

  StackOptions(title = "#$name")

  Screen {
    if (rows != null && all.isEmpty()) {
      Empty("No entries carry this tag any more.", art = "tags")
    } else {
      Card {
        if (all.isNotEmpty()) Text("${all.size} ${if (all.size == 1) "entry" else "entries"} · ${dateSpan(all.last().date, all.first().date)}", variant = Variant.Small)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
          Stat("Spent", money(spent), Modifier.weight(1f))
          if (earned > 0) Stat("Received", money(earned), Modifier.weight(1f), t.success)
          if (earned > 0) Stat("Net cost", money(spent - earned), Modifier.weight(1f))
        }
      }

      if (!cats.isNullOrEmpty()) {
        Card(gap = 12.dp) {
          SectionTitle("Where it went")
          for (c in cats) key(c.name) {
            ShareBar(c.name, c.total, maxCat, hex(c.color), "${money(c.total)} · ${if (spent != 0.0) (c.total / spent * 100).roundToInt() else 0}%")
          }
        }
      }

      TxnList(all)
    }

    FormSection("Manage tag") {
      Field("Rename", newName, { newName = it }, placeholder = name, autoCorrect = false, imeAction = ImeAction.Done, onSubmit = { rename() })
      Button("Rename on all entries", { rename() }, variant = ButtonVariant.Secondary, enabled = cleanTag(newName) != null, fullWidth = true)
      Button("Remove tag from all entries", { remove() }, variant = ButtonVariant.Danger, fullWidth = true)
      Text("Renaming to a tag you already use merges the two.", variant = Variant.Caption)
    }
  }
}
