package com.pettagam.app.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pettagam.app.App
import com.pettagam.app.ai.ReadAiSuggestion
import com.pettagam.app.ai.aiReady
import com.pettagam.app.ai.aiSuggestCategoryAndTags
import com.pettagam.app.ai.useAi
import com.pettagam.app.catalog.networkById
import com.pettagam.app.db.listAccounts
import com.pettagam.app.db.listCategories
import com.pettagam.app.db.tagTotals
import com.pettagam.app.db.useLiveQuery
import com.pettagam.app.lib.STARTER_TAGS
import com.pettagam.app.lib.dayMonth
import com.pettagam.app.lib.money
import com.pettagam.app.sms.InboxSms
import com.pettagam.app.sms.RawSms
import com.pettagam.app.sms.SmsExplain
import com.pettagam.app.sms.collapse
import com.pettagam.app.sms.explainSms
import com.pettagam.app.sms.isSmsReadingAvailable
import com.pettagam.app.sms.jsTrim
import com.pettagam.app.sms.looksLikeTxn
import com.pettagam.app.sms.readInbox
import com.pettagam.app.sms.rememberSmsPermission
import com.pettagam.app.sms.timeLabel
import com.pettagam.app.sms.viaLabel
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.Field
import com.pettagam.app.ui.PressableScale
import com.pettagam.app.ui.RadiusInput
import com.pettagam.app.ui.Sheet
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.rememberSheetRef
import com.pettagam.app.ui.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val DAY = 86_400_000L

/** A small heading between groups of lines. */
@Composable
private fun Section(title: String) = Text(title, Modifier.padding(top = 4.dp), Variant.Eyebrow)

/** One "label: value" line of the result. tone: brass | subtle (default: default). */
@Composable
private fun Line(label: String, value: String, tone: Tone = Tone.Default) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
  Text(label, Modifier.width(96.dp), Variant.Small)
  Text(value, Modifier.weight(1f), Variant.Small, tone = tone, weight = 500)
}

/**
 * Developer tools: paste an SMS or pick an old one from the inbox and see what the app makes of it:
 * parsed fields, category from your history vs the keyword rules, tag suggestions, and (on tap) the AI.
 * Nothing is saved, and already-imported messages can be tested too.
 */
@Composable
fun SmsLab() {
  val ai = useAi(::aiReady)
  val categories = useLiveQuery(listOf("categories")) { db -> listCategories(db) }.data
  val accounts = useLiveQuery(listOf("accounts")) { db -> listAccounts(db) }.data
  val used = useLiveQuery(listOf("transactions")) { db -> tagTotals(db) }.data
  val picker = rememberSheetRef()
  val scope = rememberCoroutineScope()
  var inbox by remember { mutableStateOf<List<InboxSms>>(emptyList()) }
  var body by rememberSaveable { mutableStateOf("") }
  var sms by remember { mutableStateOf<RawSms?>(null) }
  var result by remember { mutableStateOf<SmsExplain?>(null) }
  var tags by remember { mutableStateOf<List<String>>(emptyList()) }
  var aiResult by remember { mutableStateOf<ReadAiSuggestion?>(null) }
  var busy by remember { mutableStateOf<String?>(null) } // "inbox" | "ai"

  fun catName(id: String?) = if (id != null) categories?.find { it.id == id }?.name ?: id else "—"

  fun run(next: RawSms) {
    sms = next
    tags = emptyList()
    aiResult = null
    scope.launch { result = explainSms(App.db, next) }
  }

  val askSms = rememberSmsPermission { ok ->
    if (!ok) {
      busy = null
      toast.error("SMS permission is needed to read the inbox")
      return@rememberSmsPermission
    }
    scope.launch {
      try {
        val msgs = readInbox(System.currentTimeMillis() - 90 * DAY, 300)
        inbox = msgs.filter { looksLikeTxn(it.body) }.take(60)
        picker.present()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        toast.error(e.message ?: e.toString())
      } finally {
        busy = null
      }
    }
  }

  fun openInbox() {
    busy = "inbox"
    askSms()
  }

  fun askAi() {
    val s = sms ?: return
    val parsed = result?.parsed ?: return
    busy = "ai"
    scope.launch {
      try {
        val kind = parsed.type
        val mine = (categories ?: emptyList()).filter { it.kind == kind }
        val tagNames = ((used ?: emptyList()).map { it.tag } + STARTER_TAGS).distinct()
        aiResult = aiSuggestCategoryAndTags(listOfNotNull(parsed.merchant?.ifEmpty { null }, s.body.ifEmpty { null }).joinToString(" "), kind, mine.map { it.name }, tagNames)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        toast.error(e.message ?: e.toString())
      } finally {
        busy = null
      }
    }
  }

  val r = result
  val p = r?.parsed
  val source = if (r?.learnedId != null) "your history" else if (r?.ruleId != null) "keyword rule" else null
  val account = accounts?.find { it.id == r?.accountId }

  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
    Field("SMS text", body, { body = it }, placeholder = "Paste a bank SMS here", multiline = true)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
      Button("Test this text", { run(RawSms(address = "PASTED", body = body, date = System.currentTimeMillis())) }, Modifier.weight(1f), size = ButtonSize.Sm, enabled = body.isNotBlank())
      if (isSmsReadingAvailable) {
        Button("Pick from inbox", { openInbox() }, Modifier.weight(1f), variant = ButtonVariant.Secondary, size = ButtonSize.Sm, loading = busy == "inbox")
      }
    }

    if (r != null && p == null) {
      Column(Modifier.fillMaxWidth().background(theme.fill, RadiusInput).padding(12.dp), Arrangement.spacedBy(8.dp)) {
        Text("The rules can’t read this as a transaction.", variant = Variant.Small, tone = Tone.Warning)
        Line("AI next?", if (r.looksLikeTxn) "Yes, if “Read bank SMS with AI” is on" else "No (no amount, or an OTP / promo / reminder)")
        Line("Sender bank", r.senderBank ?: "—", Tone.Subtle)
        Line("Imported?", if (r.alreadyImported) "Yes, already" else "No", Tone.Subtle)
      }
    }

    val s = sms
    if (r != null && p != null && s != null) {
      Column(Modifier.fillMaxWidth().background(theme.fill, RadiusInput).padding(12.dp), Arrangement.spacedBy(8.dp)) {
        Section("Read as")
        Line("Type", if (p.atm) "ATM withdrawal" else if (p.cardPayment) "Card bill payment" else if (p.type == "income") "Income" else "Expense")
        Line("Amount", money(p.amount, true))
        Line("Merchant", p.merchant ?: "—")
        Line("Balance", if (p.balance != null) money(p.balance, true) else "—", Tone.Subtle)

        Section("Account")
        Line("Digits", if (p.last4 != null) "••${p.last4} (${if (p.instrument == "card") "card" else "account"})" else "none (${p.instrument})")
        Line(
          "Matched",
          if (account != null) "${account.name} · by ${if (r.accountBy == "sender") "sender bank" else "digits"}" else "no match: pick it when importing",
          if (account != null) Tone.Brass else Tone.Subtle,
        )
        Line("Sender bank", r.senderBank ?: "—", Tone.Subtle)

        Section("Category")
        Line("Picked", "${catName(r.categoryId)}${if (source != null) " · from $source" else ""}", if (r.categoryId != null) Tone.Brass else Tone.Subtle)
        Line("History", catName(r.learnedId), Tone.Subtle)
        Line("Rule", catName(r.ruleId), Tone.Subtle)

        Section("Payment")
        Line("Method", viaLabel(p.via) ?: "—", if (p.via != null) Tone.Brass else Tone.Subtle)
        Line("Network", networkById(r.network)?.name ?: "—", Tone.Subtle)
        Line("Saved as", r.saveAs ?: "—", if (r.saveAs?.startsWith("skipped") == true) Tone.Subtle else Tone.Brass)

        Section("Duplicates")
        Line("Imported?", if (r.alreadyImported) "Yes, already" else "No", Tone.Subtle)
        Line("Twin alert", if (r.paymentTwin) "Yes: same payment already recorded" else "No", Tone.Subtle)

        Section("Tags")
        // The real tag field, keyed per message so its AI and history hints start fresh.
        key("${s.date}-${s.body.length}") {
          TagField(
            value = tags,
            onChange = { tags = it },
            context = TagContext(categoryId = r.categoryId, merchant = p.merchant, date = s.date, text = listOf(s.body, catName(r.categoryId)).joinToString(" ")),
          )
        }
        if (ai) {
          Button("Ask AI (category + tags)", { askAi() }, variant = ButtonVariant.Tinted, size = ButtonSize.Sm, icon = "bulb", loading = busy == "ai", fullWidth = true)
          aiResult?.let { a ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Line("AI category", a.category ?: "—", Tone.Brass)
              Line("AI tags", if (a.tags.isNotEmpty()) a.tags.joinToString(", ") else "none", Tone.Brass)
            }
          }
        } else {
          Text("Turn on the AI assistant to compare with the AI’s pick.", variant = Variant.Caption)
        }
      }
    }
  }

  Sheet(picker, title = "Pick an SMS", subtitle = "Bank-looking messages from the last 90 days", scrollable = true) {
    Column(Modifier.fillMaxWidth().padding(bottom = 16.dp), Arrangement.spacedBy(6.dp)) {
      for (m in inbox) {
        // Three lines of the message, then who sent it and when: enough to tell alerts apart.
        key(m.id) {
          PressableScale(
            onPress = {
              picker.dismiss()
              body = m.body
              run(RawSms(address = m.address, body = m.body, date = m.date))
            },
            modifier = Modifier.fillMaxWidth().background(theme.surface, RoundedCornerShape(12.dp)).border(1.dp, theme.line, RoundedCornerShape(12.dp))
              .padding(horizontal = 12.dp, vertical = 10.dp),
            scaleTo = 0.98f,
            label = "${m.address}: ${m.body}",
          ) {
            Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
              Text(jsTrim(collapse(m.body)), variant = Variant.Small, tone = Tone.Default, maxLines = 3)
              Text("${m.address} · ${dayMonth(m.date, false)}, ${timeLabel(m.date)}", variant = Variant.Caption)
            }
          }
        }
      }
      if (inbox.isEmpty()) Text("No bank-looking messages in the last 90 days.", variant = Variant.Small)
    }
  }
}
