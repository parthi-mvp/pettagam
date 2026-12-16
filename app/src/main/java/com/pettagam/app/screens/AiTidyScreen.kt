package com.pettagam.app.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.pettagam.app.App
import com.pettagam.app.ai.Cat
import com.pettagam.app.ai.MerchantItem
import com.pettagam.app.ai.aiCategoriseMerchants
import com.pettagam.app.ai.aiCleanMerchants
import com.pettagam.app.db.int
import com.pettagam.app.db.listCategories
import com.pettagam.app.db.patchTransactions
import com.pettagam.app.db.str
import com.pettagam.app.lib.haptic
import com.pettagam.app.nav.Params
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.Card
import com.pettagam.app.ui.Checkbox
import com.pettagam.app.ui.Choice
import com.pettagam.app.ui.Divider
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.SegmentedControl
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.pressable
import com.pettagam.app.ui.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** type: "expense" | "income" | null (a merchant name fix) */
private data class Fix(val merchant: String, val type: String?, val to: String, val count: Int, val selected: Boolean)

// shortcut: one AI call over the 150 most frequent merchants; run again to get the next batch.
private const val LIMIT = 150

@Composable
fun AiTidyScreen(p: Params) {
  var mode by rememberSaveable { mutableStateOf("categories") } // "categories" | "merchants"
  var fixes by remember { mutableStateOf<List<Fix>?>(null) }
  var busy by remember { mutableStateOf(false) }
  val scope = rememberCoroutineScope()
  val db = App.db

  fun switchMode(m: String) {
    mode = m
    fixes = null
  }

  fun find() {
    busy = true
    scope.launch {
      try {
        if (mode == "categories") {
          val rows = db.all(
            """SELECT merchant, type, COUNT(*) AS n FROM transactions
               WHERE deleted = 0 AND category_id IS NULL AND type IN ('expense', 'income') AND merchant IS NOT NULL AND TRIM(merchant) != ''
               GROUP BY LOWER(merchant), type ORDER BY n DESC LIMIT ?""",
            listOf(LIMIT),
          )
          val cats = listCategories(db).map { Cat(it.name, it.kind) }
          val picks = if (rows.isNotEmpty()) aiCategoriseMerchants(rows.map { MerchantItem(it.str("merchant")!!, it.str("type")!!) }, cats) else emptyMap()
          fixes = picks.map { (i, to) -> Fix(rows[i].str("merchant")!!, rows[i].str("type"), to, rows[i].int("n") ?: 0, true) }
        } else {
          val rows = db.all(
            """SELECT merchant, COUNT(*) AS n FROM transactions WHERE deleted = 0 AND merchant IS NOT NULL AND TRIM(merchant) != ''
               GROUP BY merchant ORDER BY n DESC LIMIT ?""",
            listOf(LIMIT),
          )
          val picks = if (rows.isNotEmpty()) aiCleanMerchants(rows.map { it.str("merchant")!! }) else emptyMap()
          fixes = picks.map { (i, to) -> Fix(rows[i].str("merchant")!!, null, to, rows[i].int("n") ?: 0, true) }
        }
        haptic.success()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        haptic.error()
        toast.error(e.message ?: e.toString())
      } finally {
        busy = false
      }
    }
  }

  fun apply() {
    val list = fixes ?: return
    busy = true
    scope.launch {
      try {
        val cats = listCategories(db)
        var n = 0
        for (f in list.filter { it.selected }) {
          if (f.type != null) {
            val id = cats.find { it.name == f.to && it.kind == f.type }?.id
            if (id != null) n += patchTransactions(db, "category_id IS NULL AND type = ? AND LOWER(merchant) = LOWER(?)", listOf(f.type, f.merchant)) { it.copy(categoryId = id) }
          } else {
            n += patchTransactions(db, "merchant = ?", listOf(f.merchant)) { it.copy(merchant = f.to) }
          }
        }
        haptic.success()
        toast.success("$n transaction${if (n == 1) "" else "s"} updated")
        fixes = null
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        haptic.error()
        toast.error(e.message ?: e.toString())
      } finally {
        busy = false
      }
    }
  }

  fun toggle(i: Int) {
    haptic.selection()
    fixes = fixes?.mapIndexed { j, f -> if (j == i) f.copy(selected = !f.selected) else f }
  }

  val list = fixes
  val selected = list?.count { it.selected } ?: 0

  Screen {
    SegmentedControl(listOf(Choice("categories", "Fix categories"), Choice("merchants", "Clean merchant names")), mode, { switchMode(it) })
    Card {
      Text(
        (if (mode == "categories") "Finds transactions with no category and suggests one from the merchant name."
        else "Turns names like “UPI-SWIGGY8@ICICI” into “Swiggy” so reports group them together.") +
          " Only merchant names are sent to the AI. Nothing changes until you tap Apply.",
        variant = Variant.Small,
      )
      Button(if (busy && list == null) "Asking AI…" else "Find suggestions", { find() }, icon = "bulb", loading = busy && list == null, enabled = !busy, fullWidth = true)
    }

    if (list != null) {
      Card(gap = 0.dp) {
        Text(if (list.isNotEmpty()) "${list.size} suggestion${if (list.size == 1) "" else "s"}" else "Nothing to fix", variant = Variant.Heading)
        list.forEachIndexed { i, f ->
          key("${f.merchant}|${f.type}") {
            Column {
              if (i > 0) Divider()
              Row(
                Modifier.fillMaxWidth().pressable(1f, role = Role.Checkbox, selected = f.selected) { toggle(i) }.padding(vertical = 10.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
              ) {
                Checkbox(f.selected)
                Column(Modifier.weight(1f)) {
                  Text(f.merchant, maxLines = 1)
                  Text("→ ${f.to} · ${f.count} transaction${if (f.count == 1) "" else "s"}", variant = Variant.Small, maxLines = 1)
                }
              }
            }
          }
        }
        if (list.isNotEmpty()) Button("Apply $selected", { apply() }, loading = busy, enabled = selected > 0 && !busy, fullWidth = true)
      }
    }
  }
}
