package com.pettagam.app.components

import com.pettagam.app.theme.theme
import com.pettagam.app.theme.hex
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.Alignment
import androidx.compose.foundation.border
import com.pettagam.app.ui.pressable
import com.pettagam.app.ui.glow
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.RadiusCard
import com.pettagam.app.ui.IconTile
import com.pettagam.app.ui.GroupLabel
import com.pettagam.app.ui.GlowHero
import com.pettagam.app.ui.FormSection
import com.pettagam.app.ui.Divider
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Column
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
  val hasKey = remember(baseUrl, ai) { useAi.hasKeyFor(baseUrl) }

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

  val unsaved = enabled != ai.enabled || sms != ai.sms || lang != ai.lang || transactions != ai.transactions || (transactions && notes != ai.notes) ||
    baseUrl.trim() != ai.baseUrl || model.trim() != ai.model || apiKey.isNotBlank()

  Screen(footer = { Button("Save", { save() }, size = ButtonSize.Lg, fullWidth = true, icon = "check", loading = busy == "save", enabled = busy == null) }) {
    // The saved state, not the switch's: nothing is on until Save.
    GlowHero(
      "ms:auto_awesome", theme.primary, if (ai.enabled) "AI is on" else "AI is off",
      if (unsaved) "You have changes that aren’t saved yet"
      else if (ai.enabled) "Using ${CLAUDE_MODELS.find { it.first == ai.model }?.second ?: ai.model}"
      else "Reads bank SMS, sorts spending and answers questions",
    ) { SwitchRow("Use AI", enabled, { enabled = it }) }

    Column(Modifier.fillMaxWidth().padding(top = 10.dp), Arrangement.spacedBy(8.dp)) {
      GroupLabel("AI provider")
      Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) {
        ProviderTile("Claude", "By Anthropic", "ms:auto_awesome", "#D97757", claude) { pick("claude") }
        ProviderTile("OpenAI", "Or any compatible API", "ms:hub", "#12A150", !claude) { pick("openai") }
      }
    }

    FormSection("Connection", card = true) {
      Field(
        if (claude) "Claude API key" else "API key", apiKey, { apiKey = it },
        placeholder = if (hasKey) "Saved. Type to replace" else if (claude) "sk-ant-…" else "sk-…",
        visual = PasswordVisualTransformation(), keyboard = KeyboardType.Password,
        capitalization = KeyboardCapitalization.None, autoCorrect = false,
        hint = if (claude) "Create one at platform.claude.com. Requests are billed to that account." else null,
      )
      if (claude) {
        Chips(CLAUDE_MODELS.map { Choice(it.first, it.second) }, model, { model = it }, label = "Model")
        Text("Opus gives the best analysis. Sonnet costs about half, and Haiku the least.", variant = Variant.Caption)
      } else {
        Field(
          "Base URL", baseUrl, { baseUrl = it }, placeholder = AI_DEFAULTS.baseUrl, capitalization = KeyboardCapitalization.None, autoCorrect = false,
          keyboard = KeyboardType.Uri, hint = "Any OpenAI-compatible API",
        )
        Field("Model", model, { model = it }, placeholder = AI_DEFAULTS.model, capitalization = KeyboardCapitalization.None, autoCorrect = false)
      }
      Button("Test connection", { test() }, variant = ButtonVariant.Secondary, loading = busy == "test", enabled = busy == null, fullWidth = true)
      if (hasKey) Button("Remove API key", { removeKey() }, variant = ButtonVariant.Link, size = ButtonSize.Sm, enabled = busy == null, fullWidth = true)
    }

    if (enabled) {
      FormSection("What AI can see", card = true) {
        SwitchRow(
          "Read bank SMS with AI", sms, { sms = it },
          description = "Sends alerts the app can’t read, with names, account digits, UPI IDs and balances masked",
        )
        Divider()
        SwitchRow(
          "Let AI see single transactions", transactions, { transactions = it },
          description = "Merchant, amount, date, category and account of entries that match your question. Off: totals only",
        )
        if (transactions) {
          Divider()
          SwitchRow("…and the notes you typed", notes, { notes = it }, description = "Bank SMS text saved with an entry is never sent")
        }
      }
      FormSection("Answer language", card = true) { Chips(listOf(Choice("en", "English"), Choice("ta", "தமிழ்")), lang, { lang = it }) }
    }

    FormSection("Your privacy", card = true) {
      Fact("lock", "#12A150", "The key stays in this phone’s keychain and is never synced.")
      Fact(
        "ms:shield", "#1D6FE0",
        "Only what a feature needs is sent to your provider: SMS (only if you turn that on, with personal details masked), the text of statements you pick (account numbers and your address masked), text you type, bill photos, and files or photos you give the assistant (photos go as they are), " +
          "merchant names when tidying, and totals, merchant names, balances, bills, investment and goal details for summaries and questions.",
      )
      Fact("ms:mic", "#7A5AF8", "When you talk to it, your phone’s speech service turns your voice into text.")
      Fact("ms:payments", "#C98A0B", "Each request is billed to your key.")
    }
  }
}

@Composable
private fun RowScope.ProviderTile(name: String, about: String, icon: String, color: String, on: Boolean, onPress: () -> Unit) {
  val tint = hex(color)
  Column(
    Modifier.weight(1f).fillMaxHeight().pressable(0.97f, "selection", label = "$name. $about", role = Role.RadioButton, selected = on, onPress = onPress)
      .glow(tint).let { if (on) it.border(1.5.dp, tint, RadiusCard) else it }.padding(14.dp),
    Arrangement.spacedBy(10.dp),
  ) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Top) {
      IconTile(icon, color = tint, size = 36)
      if (on) Icon("check", 18, tint, 2.4f)
    }
    Column {
      Text(name, weight = 600, maxLines = 1)
      Text(about, variant = Variant.Caption, maxLines = 2)
    }
  }
}

/** One plain fact with its icon. */
@Composable
internal fun Fact(icon: String, color: String, text: String) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
  IconTile(icon, color = hex(color), size = 30)
  Text(text, Modifier.weight(1f).padding(top = 4.dp), Variant.Small)
}
