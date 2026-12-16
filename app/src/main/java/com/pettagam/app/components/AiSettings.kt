package com.pettagam.app.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.pettagam.app.ai.AI_DEFAULTS
import com.pettagam.app.ai.AiConfig
import com.pettagam.app.ai.CLAUDE_MODELS
import com.pettagam.app.ai.CLAUDE_URL
import com.pettagam.app.ai.Message
import com.pettagam.app.ai.chat
import com.pettagam.app.ai.isClaude
import com.pettagam.app.ai.supportsTools
import com.pettagam.app.ai.useAi
import com.pettagam.app.lib.haptic
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.Card
import com.pettagam.app.ui.Choice
import com.pettagam.app.ui.Chips
import com.pettagam.app.ui.Field
import com.pettagam.app.ui.SwitchRow
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val HTTPS = Regex("^https://\\S+$", RegexOption.IGNORE_CASE)

/** More → AI assistant: key, endpoint and model for any OpenAI-compatible API. */
@Composable
fun AiSettings() {
  val ai = useAi()
  var enabled by rememberSaveable { mutableStateOf(ai.enabled) }
  var sms by rememberSaveable { mutableStateOf(ai.sms) }
  var lang by rememberSaveable { mutableStateOf(ai.lang) }
  var transactions by rememberSaveable { mutableStateOf(ai.transactions) }
  var notes by rememberSaveable { mutableStateOf(ai.notes) }
  var apiKey by remember { mutableStateOf("") } // not rememberSaveable: the key must never land in saved instance state
  var baseUrl by rememberSaveable { mutableStateOf(ai.baseUrl) }
  var model by rememberSaveable { mutableStateOf(ai.model) }
  var busy by remember { mutableStateOf<String?>(null) } // "save" | "test"
  val scope = rememberCoroutineScope()
  val claude = isClaude(baseUrl)
  val hasKey = remember(claude, ai) { useAi.hasKeyFor(baseUrl) }

  fun pick(provider: String) {
    if ((provider == "claude") == claude) return
    baseUrl = if (provider == "claude") CLAUDE_URL else AI_DEFAULTS.baseUrl
    model = if (provider == "claude") CLAUDE_MODELS[0].first else AI_DEFAULTS.model
    apiKey = "" // a key typed for one company must not go to the other
  }

  fun draft() = AiConfig(enabled, sms, lang, baseUrl.trim().ifEmpty { AI_DEFAULTS.baseUrl }, model.trim(), transactions, transactions && notes)
  // The key is a bearer token: never send it over plain http.
  fun invalid() = if (!HTTPS.matches(draft().baseUrl)) "Base URL must start with https://" else if (draft().model.isEmpty()) "Enter a model name" else null

  fun run(kind: String, fn: suspend () -> Unit) {
    val err = invalid()
    if (err != null) {
      toast.error(err)
      return
    }
    busy = kind
    scope.launch {
      try {
        fn()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        haptic.error()
        toast.error(e.message ?: e.toString())
      } finally {
        busy = null
      }
    }
  }

  fun save() = run("save") {
    if (enabled && apiKey.trim().isEmpty() && !hasKey) throw Exception("Add an API key to turn AI on")
    val key = apiKey.trim()
    if (key.isEmpty()) useAi.save(draft()) else useAi.save(draft(), key)
    apiKey = ""
    haptic.success()
    toast.success("AI settings saved")
  }

  fun test() = run("test") {
    chat(listOf(Message("user", "Reply with the word OK.")), override = draft(), apiKey = apiKey.trim().ifEmpty { null })
    val tools = supportsTools(draft(), apiKey.trim().ifEmpty { null })
    haptic.success()
    if (tools) toast.success("Connected", "This model can look up your data and make reports.")
    else toast.warning("Connected, with simple answers only", "This model can’t use lookups, so there are no reports. Try another model.")
  }

  fun removeKey() = run("save") {
    useAi.save(draft().copy(enabled = false), null)
    enabled = false
    apiKey = ""
    toast.info("API key removed")
  }

  Card(gap = 12.dp) {
    SwitchRow("Use AI", enabled, { enabled = it }, description = "SMS reading, categories, summaries and Q&A")
    if (enabled) {
      SwitchRow(
        "Read bank SMS with AI", sms, { sms = it },
        description = "Sends alerts the app can’t read, with names, account digits, UPI IDs and balances masked",
      )
    }
    if (enabled) {
      SwitchRow(
        "Let AI see single transactions", transactions, { transactions = it },
        description = "Merchant, amount, date, category and account of entries that match your question. Off: totals only",
      )
      if (transactions) SwitchRow("…and the notes you typed", notes, { notes = it }, description = "Bank SMS text saved with an entry is never sent")
    }
    if (enabled) {
      Chips(listOf(Choice("en", "English"), Choice("ta", "தமிழ்")), lang, { lang = it }, label = "Answer language")
    }
    Chips(listOf(Choice("openai", "OpenAI or compatible"), Choice("claude", "Claude")), if (claude) "claude" else "openai", { pick(it) }, label = "AI provider")
    Field(
      if (claude) "Claude API key" else "API key", apiKey, { apiKey = it },
      placeholder = if (hasKey) "Saved. Type to replace" else if (claude) "sk-ant-…" else "sk-…",
      visual = PasswordVisualTransformation(), keyboard = KeyboardType.Password,
      capitalization = KeyboardCapitalization.None, autoCorrect = false,
    )
    if (claude) Text("Create one at platform.claude.com. Requests are billed to that account.", variant = Variant.Caption)
    if (!claude) Field(
      "Base URL", baseUrl, { baseUrl = it }, placeholder = AI_DEFAULTS.baseUrl, capitalization = KeyboardCapitalization.None, autoCorrect = false,
      keyboard = KeyboardType.Uri, hint = "Any OpenAI-compatible API",
    )
    if (claude) {
      Chips(CLAUDE_MODELS.map { Choice(it.first, it.second) }, model, { model = it }, label = "Model")
      Text("Opus gives the best analysis. Sonnet costs about half, and Haiku the least.", variant = Variant.Caption)
    } else Field("Model", model, { model = it }, placeholder = AI_DEFAULTS.model, capitalization = KeyboardCapitalization.None, autoCorrect = false)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
      Button("Save", { save() }, Modifier.weight(1f), size = ButtonSize.Sm, loading = busy == "save", enabled = busy == null)
      Button("Test connection", { test() }, Modifier.weight(1f), variant = ButtonVariant.Secondary, size = ButtonSize.Sm, loading = busy == "test", enabled = busy == null)
    }
    if (hasKey) Button("Remove API key", { removeKey() }, variant = ButtonVariant.Link, size = ButtonSize.Sm, enabled = busy == null, fullWidth = true)
    Text(
      "The key stays in this phone’s keychain and is never synced. Only what a feature needs is sent to your provider: SMS " +
        "(only if you turn that on, with personal details masked), text you type or bill photos you pick, merchant names when tidying, " +
        "and totals, merchant names, balances, bills, investment and goal details for summaries and questions. When you talk to it, your phone’s speech service turns your voice into text. Each request is billed to your key.",
      variant = Variant.Small,
    )
  }
}
