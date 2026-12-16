package com.pettagam.app.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.pettagam.app.App
import com.pettagam.app.catalog.CATEGORY_COLORS
import com.pettagam.app.db.createCategory
import com.pettagam.app.db.listCategories
import com.pettagam.app.db.useLiveQuery
import com.pettagam.app.lib.haptic
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.Sheet
import com.pettagam.app.ui.rememberSheetRef
import com.pettagam.app.ui.toast
import kotlinx.coroutines.launch

/** Opens the new-category sheet it is passed to. kind: "expense" | "income". */
@Stable
class CategoryCreateRef {
  internal var opener: ((String, String) -> Unit)? = null
  fun open(name: String, kind: String) { opener?.invoke(name, kind) }
}

@Composable
fun rememberCategoryCreateRef() = remember { CategoryCreateRef() }

/**
 * "New category" as a sheet over the category chooser: the full form (preview, name, kind, icon, colour)
 * with the typed name filled in. Names are unique per kind ignoring case: a clash says so under the name
 * and offers the existing one instead. `onCreated` gets the id of the category to select.
 */
@Composable
fun CategoryCreateSheet(ref: CategoryCreateRef, onCreated: (String) -> Unit) {
  val sheet = rememberSheetRef()
  val categories = useLiveQuery(listOf("categories")) { listCategories(it) }.data
  var draft by remember { mutableStateOf(CategoryDraft("", "expense", "bag", CATEGORY_COLORS[0])) }
  var busy by remember { mutableStateOf(false) }

  SideEffect {
    ref.opener = { name, kind ->
      val n = name.trim()
      // Start from the icon the name suggests and the next colour in the palette.
      draft = CategoryDraft(n, kind, categoryIcon(n, kind, null), CATEGORY_COLORS[(categories?.size ?: 0) % CATEGORY_COLORS.size])
      sheet.present()
    }
  }

  val typed = draft.name.trim().replace(Regex("\\s+"), " ")
  val clash = if (typed.isNotEmpty()) categories?.find { it.kind == draft.kind && it.name.lowercase() == typed.lowercase() } else null

  val done = { id: String ->
    sheet.dismiss()
    onCreated(id)
  }

  val add: () -> Unit = add@{
    if (typed.isEmpty() || clash != null || busy) return@add
    busy = true
    // App.scope: the write finishes even if the chooser closes meanwhile.
    App.scope.launch {
      try {
        val id = createCategory(App.db, typed, draft.kind, icon = draft.icon, color = draft.color)
        haptic.success()
        toast.success("$typed added")
        done(id)
      } finally {
        busy = false
      }
    }
  }

  Sheet(
    sheet, title = "New category", scrollable = true,
    footer = { Button(if (clash != null) "Already exists" else "Add category", add, size = ButtonSize.Lg, fullWidth = true, enabled = typed.isNotEmpty() && clash == null, loading = busy) },
  ) {
    CategoryFields(
      draft, { draft = it }, autoFocus = draft.name.isEmpty(),
      error = clash?.let { "There’s already a ${it.kind} category called “${it.name}”." },
      errorAction = if (clash != null) ({ Button("Use “${clash.name}”", { done(clash.id) }, size = ButtonSize.Sm, variant = ButtonVariant.Tinted) }) else null,
    )
  }
}
