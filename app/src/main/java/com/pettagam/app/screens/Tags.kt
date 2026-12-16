package com.pettagam.app.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pettagam.app.db.tagTotals
import com.pettagam.app.db.useLiveQuery
import com.pettagam.app.lib.dateSpan
import com.pettagam.app.lib.money
import com.pettagam.app.nav.Params
import com.pettagam.app.nav.router
import com.pettagam.app.ui.Card
import com.pettagam.app.ui.Divider
import com.pettagam.app.ui.Empty
import com.pettagam.app.ui.ListRow
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.SearchBox
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Variant

/** Every tag with what was spent under it: a trip's total cost, office spends still to claim back. */
@Composable
fun TagsScreen(p: Params) {
  val tags = useLiveQuery(listOf("transactions")) { tagTotals(it) }.data
  var query by rememberSaveable { mutableStateOf("") }
  val q = query.trim().lowercase()
  val shown = (tags ?: emptyList()).filter { q.isEmpty() || it.tag.lowercase().contains(q) }

  Screen {
    Text(
      "Tags group spending across categories: a trip, a wedding, office expenses to claim back. Add them to any transaction, below the note.",
      variant = Variant.Small,
    )
    if (tags != null && tags.isNotEmpty()) SearchBox(query, { query = it }, "Search tags")
    if (tags != null && tags.isEmpty()) {
      Empty("No tags yet. Open a transaction and add one, like “Goa trip”.", art = "tags")
    } else if (q.isNotEmpty() && shown.isEmpty()) {
      Empty("No tag matches “${query.trim()}”", art = "search")
    } else {
      Card(padded = false, gap = 0.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)) {
          shown.forEachIndexed { i, t ->
            key(t.tag) {
              if (i > 0) Divider()
              ListRow(
                t.tag,
                icon = "tag",
                subtitle = "${t.count} ${if (t.count == 1) "entry" else "entries"} · ${dateSpan(t.first, t.last)}",
                right = money(t.spent),
                rightSub = if (t.earned > 0) "+${money(t.earned)} in" else null,
                onPress = { router.push("/tag", "name" to t.tag) },
              )
            }
          }
        }
      }
    }
  }
}
