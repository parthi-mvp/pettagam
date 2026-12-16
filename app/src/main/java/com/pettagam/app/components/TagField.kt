package com.pettagam.app.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.pettagam.app.ai.aiCompleteTag
import com.pettagam.app.ai.aiReady
import com.pettagam.app.db.tagHints
import com.pettagam.app.db.tagTotals
import com.pettagam.app.db.useLiveQuery
import com.pettagam.app.lib.STARTER_TAGS
import com.pettagam.app.lib.cleanTag
import com.pettagam.app.lib.closeTag
import com.pettagam.app.lib.hasTag
import com.pettagam.app.lib.haptic
import com.pettagam.app.lib.mergeHints
import com.pettagam.app.lib.rankTagMatches
import com.pettagam.app.lib.ruleTags
import com.pettagam.app.lib.toggleTag
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.RadiusChip
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.TextInput
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.fieldSurface
import com.pettagam.app.ui.pressable
import com.pettagam.app.ui.tap
import com.pettagam.app.ui.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val SUGGESTIONS = 8

@Composable
private fun TagChip(label: String, picked: Boolean, hint: Boolean = false, onPress: () -> Unit) {
  val c = theme
  Row(
    Modifier.pressable(0.96f, label = if (picked) "Remove tag $label" else "Add tag $label", onPress = onPress).clip(RadiusChip)
      .background(if (picked) c.primary else c.primarySoft).height(28.dp).padding(start = if (picked) 12.dp else 8.dp, end = if (picked) 8.dp else 12.dp),
    Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
  ) {
    if (!picked) Icon(if (hint) "bulb" else "plus", 12, c.primaryFg, 2.4f)
    Text(label, variant = Variant.Small, weight = 500, color = if (picked) c.onPrimary else c.primaryFg)
    if (picked) Icon("close", 12, c.onPrimary, 2.4f)
  }
}

/** What the entry is, for suggesting tags: its category and merchant, its date, and the words around it. */
data class TagContext(val categoryId: String? = null, val merchant: String? = null, val date: Long, val text: String, val excludeId: String? = null)

/**
 * Optional tags for a transaction: picked tags as removable chips, a box to type a new one, and
 * one-tap suggestions. "Suggested" ones fit this entry (your history for this merchant, category and
 * the last few days, then the message wording); the rest are your recent tags. Typing filters them.
 * `aiHints`: tags the AI picked for this entry, shown first in the Suggested row. `aiSuggest` adds an
 * "Ask AI" chip: called with every tag name the AI may choose from, returns its picks. `onFocusChange`:
 * the tag box gained or lost focus (the form hides its sticky Save bar so suggestions aren't covered).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagField(
  value: List<String>, onChange: (List<String>) -> Unit, context: TagContext? = null, aiHints: List<String> = emptyList(),
  aiSuggest: (suspend (List<String>) -> List<String>)? = null, onFocusChange: ((Boolean) -> Unit)? = null,
) {
  val subtle = theme.fgSubtle
  val used = useLiveQuery(listOf("transactions")) { tagTotals(it) }.data
  val history = useLiveQuery(listOf("transactions"), context?.categoryId, context?.merchant, context?.date, context?.excludeId) { d ->
    if (context != null) tagHints(d, context.date, context.categoryId, context.merchant, context.excludeId) else emptyList()
  }.data
  var asked by remember { mutableStateOf<List<String>?>(null) }
  var asking by remember { mutableStateOf(false) }
  val hints = mergeHints(aiHints + asked.orEmpty() + history.orEmpty(), if (context != null) ruleTags(context.text) else emptyList(), value)
  var draft by rememberSaveable { mutableStateOf("") }
  val q = draft.trim().lowercase()
  val scope = rememberCoroutineScope()

  val usedTags = used.orEmpty().map { it.tag }
  val known = usedTags + STARTER_TAGS.filter { s -> usedTags.none { it.lowercase() == s.lowercase() } }
  // Typing: your own tags first, typos forgiven ("goa trp" → Goa trip). Not typing: the rest of your tags.
  val suggestions = (if (q.isNotEmpty()) rankTagMatches(draft, known) else known.filter { !hasTag(hints, it) })
    .filter { !hasTag(value, it) }
    .take(SUGGESTIONS)

  // Then the AI, once typing pauses: up to 3 ideas for this entry around what's typed. Debounced, at
  // least 3 letters, and skipped when one of your tags already matches exactly.
  val aiOn = aiReady()
  var typedAi by remember { mutableStateOf<Pair<String, List<String>>?>(null) }
  val exactLocal = known.any { it.lowercase() == q }
  LaunchedEffect(q, aiOn, exactLocal) {
    if (!aiOn || q.length < 3 || exactLocal) return@LaunchedEffect
    delay(700)
    try {
      typedAi = q to aiCompleteTag(q, context?.text ?: "", known)
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      // quiet: your own tags are still there
    }
  }
  val aiTyped = typedAi?.takeIf { it.first == q }?.second?.filter { !hasTag(value, it) && !hasTag(suggestions, it) }.orEmpty()
  val aiWaiting = aiOn && q.length >= 3 && !exactLocal && typedAi?.first != q

  val askAi = {
    if (aiSuggest != null && !asking) {
      asking = true
      scope.launch {
        try {
          asked = aiSuggest(known)
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          haptic.error()
          toast.error(e.message ?: e.toString())
        } finally {
          asking = false
        }
      }
    }
  }

  val toggle = { tag: String ->
    haptic.selection()
    onChange(toggleTag(value, tag))
    draft = ""
  }
  // A typed tag that's really one you have ("goa trip", "Goa trp") uses yours, so typos don't make near-copies.
  val addDraft: () -> Unit = add@{
    val t = cleanTag(draft) ?: run { draft = ""; return@add }
    val mine = closeTag(t, known)
    if (mine != null && mine != t && !hasTag(value, mine)) toast.info("Used your tag “$mine”")
    val tag = mine ?: t
    if (!hasTag(value, tag)) toggle(tag) else { draft = "" }
  }
  var focused by remember { mutableStateOf(false) }

  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
    Text("Tags (optional)", variant = Variant.Small)
    if (value.isNotEmpty()) FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
      for (t in value) TagChip(t, picked = true) { toggle(t) }
    }
    Row(Modifier.fillMaxWidth().fieldSurface(12).height(40.dp).padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
      Icon("tag", 16, subtle)
      TextInput(
        draft, { draft = it }, Modifier.weight(1f).semantics { contentDescription = "Add a tag" }, "Add a tag, e.g. Goa trip",
        imeAction = ImeAction.Done, onSubmit = { addDraft() }, autoCorrect = false,
        onFocus = { f ->
          if (f != focused) {
            focused = f
            onFocusChange?.invoke(f)
            // A tag typed but not confirmed is kept when the field loses focus (e.g. tapping Save).
            if (!f) addDraft()
          }
        },
      )
      if (q.isNotEmpty()) Text("Add", Modifier.tap("Add tag ${draft.trim()}") { addDraft() }, Variant.Small, weight = 500, tone = Tone.Primary)
    }
    if ((hints.isNotEmpty() || (aiSuggest != null && asked.isNullOrEmpty())) && q.isEmpty()) {
      FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        Text("Suggested", variant = Variant.Caption)
        for (t in hints) TagChip(t, picked = false, hint = true) { toggle(t) }
        if (asked != null && asked!!.isEmpty() && hints.isEmpty()) Text("AI: no tag fits", variant = Variant.Caption)
        if (aiSuggest != null && asked == null && asking) AiThinking("Asking AI", 2)
        if (aiSuggest != null && asked == null && !asking) Row(
          Modifier.pressable(0.96f, label = "Ask AI for tags", enabled = !asking) { askAi() }.dashedBorder(theme.lineStrong, 10.dp).height(28.dp).padding(horizontal = 12.dp),
          Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
        ) {
          Icon("bulb", 12, subtle, 2.4f)
          Text("Ask AI", variant = Variant.Small, weight = 500)
        }
      }
    }
    if (suggestions.isNotEmpty()) FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
      Text(if (q.isNotEmpty()) "Your tags" else "More tags", variant = Variant.Caption)
      for (t in suggestions) TagChip(t, picked = false) { toggle(t) }
    }
    if (q.isNotEmpty() && aiWaiting) AiThinking(chips = 2)
    if (q.isNotEmpty() && !aiWaiting && aiTyped.isNotEmpty()) FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
      Text("AI", variant = Variant.Caption)
      for (t in aiTyped) TagChip(t, picked = false, hint = true) { toggle(t) }
    }
  }
}
