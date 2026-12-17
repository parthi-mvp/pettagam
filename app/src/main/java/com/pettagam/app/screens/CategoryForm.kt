package com.pettagam.app.screens

import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.unit.dp
import com.pettagam.app.App
import com.pettagam.app.catalog.CATEGORY_COLORS
import com.pettagam.app.components.CategoryDraft
import com.pettagam.app.components.CategoryFields
import com.pettagam.app.components.categoryIcon
import com.pettagam.app.db.Category
import com.pettagam.app.db.getCategory
import com.pettagam.app.db.listCategories
import com.pettagam.app.db.newCategoryId
import com.pettagam.app.db.save
import com.pettagam.app.db.softDelete
import com.pettagam.app.lib.haptic
import com.pettagam.app.nav.Params
import com.pettagam.app.nav.StackOptions
import com.pettagam.app.nav.router
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.ui.DialogButton
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.dialog
import com.pettagam.app.ui.tap
import com.pettagam.app.ui.toast
import kotlinx.coroutines.launch

/** Picked to read on light and dark surfaces, as an icon and as a 13% tile tint. */
private val COLORS = CATEGORY_COLORS

@Composable
fun CategoryFormScreen(p: Params) {
  val id = p["id"]?.ifEmpty { null }
  var kind by rememberSaveable { mutableStateOf(p["kind"]?.takeIf { it == "income" } ?: "expense") }
  var name by rememberSaveable { mutableStateOf("") }
  var icon by rememberSaveable { mutableStateOf("ms:category") }
  var color by rememberSaveable { mutableStateOf(COLORS[0]) }
  var loaded by rememberSaveable { mutableStateOf(id == null) }
  // One save per tap: a double tap must not add the category twice.
  var saving by remember { mutableStateOf(false) }

  LaunchedEffect(id) {
    if (id == null || loaded) return@LaunchedEffect
    val c = getCategory(App.db, id) ?: return@LaunchedEffect
    kind = c.kind
    name = c.name
    icon = categoryIcon(c.name, null, c.icon)
    color = c.color
    loaded = true
  }

  fun onSave() {
    val n = name.trim()
    if (saving) return
    if (n.isEmpty()) return dialog("Enter a name", "e.g. \"Pets\", \"Gifts\" or \"Side income\"")
    val k = kind
    saving = true
    App.scope.launch {
      val clash = listCategories(App.db).find { it.kind == k && it.id != id && it.name.lowercase() == n.lowercase() }
      if (clash != null) {
        saving = false
        return@launch dialog("Already exists", "There’s already a $k category called “${clash.name}”.")
      }
      save(App.db, Category(id = id ?: newCategoryId(App.db, k, n) ?: "", name = n, kind = k, color = color, icon = icon))
      haptic.success()
      toast.success(if (id != null) "Category saved" else "$n added")
      router.back()
    }.invokeOnCompletion { if (it != null) saving = false } // saved: the page is closing, a second tap mustn't save again
  }

  fun onDelete() = dialog(
    "Delete category?", "Transactions already in it keep the label; it just won’t be offered for new ones.",
    listOf(
      DialogButton("Cancel", "cancel"),
      DialogButton("Delete", "destructive") {
        App.scope.launch {
          softDelete(App.db, "categories", id!!)
          router.back()
        }
      },
    ),
  )

  StackOptions(title = if (id != null) "Edit category" else "New category")
  if (!loaded) return

  Screen(footer = { Button(if (id != null) "Save changes" else "Add category", { onSave() }, size = ButtonSize.Lg, fullWidth = true) }) {
    CategoryFields(
      CategoryDraft(name, kind, icon, color),
      { d ->
        name = d.name
        kind = d.kind
        icon = d.icon
        color = d.color
      },
      autoFocus = id == null,
    )

    if (id != null) {
      Box(Modifier.fillMaxWidth().tap { onDelete() }.padding(vertical = 10.dp), Alignment.Center) {
        Text("Delete category", variant = Variant.Label, tone = Tone.Danger)
      }
    }
  }
}
