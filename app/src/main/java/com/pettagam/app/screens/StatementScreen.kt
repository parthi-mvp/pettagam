package com.pettagam.app.screens

import android.net.Uri
import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.pettagam.app.App
import com.pettagam.app.ai.aiReady
import com.pettagam.app.components.AccountPicker
import com.pettagam.app.components.Fact
import com.pettagam.app.components.StatementScan
import com.pettagam.app.components.WorkProgress
import com.pettagam.app.db.Account
import com.pettagam.app.db.getSetting
import com.pettagam.app.db.listAccounts
import com.pettagam.app.db.listCategories
import com.pettagam.app.db.setSetting
import com.pettagam.app.db.useLiveQuery
import com.pettagam.app.lib.dateLabel
import com.pettagam.app.lib.dayMonth
import com.pettagam.app.lib.haptic
import com.pettagam.app.lib.moneyExact
import com.pettagam.app.lib.tidyName
import com.pettagam.app.nav.Params
import com.pettagam.app.nav.router
import com.pettagam.app.sms.importCandidates
import com.pettagam.app.statement.LockedStatement
import com.pettagam.app.statement.Missing
import com.pettagam.app.statement.ReadProgress
import com.pettagam.app.statement.Review
import com.pettagam.app.statement.Statement
import com.pettagam.app.statement.StatementError
import com.pettagam.app.statement.accountFor
import com.pettagam.app.statement.correctOpening
import com.pettagam.app.statement.dismissFinding
import com.pettagam.app.statement.dismissedFindings
import com.pettagam.app.statement.effect
import com.pettagam.app.statement.findings
import com.pettagam.app.statement.newAccountParams
import com.pettagam.app.statement.openStatement
import com.pettagam.app.statement.review
import com.pettagam.app.statement.settled
import com.pettagam.app.statement.statementOf
import com.pettagam.app.ai.Attachment
import com.pettagam.app.ai.pickDocument
import com.pettagam.app.theme.hex
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.Checkbox
import com.pettagam.app.ui.DialogButton
import com.pettagam.app.ui.Divider
import com.pettagam.app.ui.Field
import com.pettagam.app.ui.FormSection
import com.pettagam.app.ui.GlowHero
import com.pettagam.app.ui.IconTile
import com.pettagam.app.ui.ListRow
import com.pettagam.app.ui.Reading
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.dialog
import com.pettagam.app.ui.pressable
import com.pettagam.app.ui.tap
import com.pettagam.app.ui.toast
import kotlinx.coroutines.launch

/** Setting: up to when this account matched its statement. */
internal fun statementKey(accountId: String) = "statement.ok.$accountId"

/** The statement being checked (or read), in memory only: kept while an entry opened from it is edited, or the person looks elsewhere. */
private object Current {
  var statement by mutableStateOf<Statement?>(null)
  var accountId by mutableStateOf<String?>(null)
  /** The accounts there were when a new one was started from here: the one that isn't among them gets picked. */
  var known by mutableStateOf<Set<String>?>(null)
  var progress by mutableStateOf<ReadProgress?>(null)
  /** Files handed over by the assistant, to be read as soon as the screen opens. */
  var waiting by mutableStateOf<List<Attachment>?>(null)
}

/** Opens this screen on files that are already open (Ask your money). */
internal fun readStatementFiles(files: List<Attachment>) {
  Current.waiting = files
  router.push("/statement")
}

private fun fits(a: Account, s: Statement) = if (s.card) a.type == "credit_card" else a.type == "bank" || a.type == "overdraft"

/** More → Check a statement: a bank or card statement against the entries here; adds what's missing. */
@Composable
fun StatementScreen(@Suppress("UNUSED_PARAMETER") p: Params) {
  var locked by remember { mutableStateOf<Uri?>(null) }
  var password by remember { mutableStateOf("") }
  var wrong by remember { mutableStateOf(false) }
  var busy by remember { mutableStateOf(false) }
  val accounts = useLiveQuery(listOf("accounts")) { listAccounts(it) }.data

  fun read(uri: Uri?, pass: String? = null, open: suspend () -> Statement = { openStatement(uri!!, pass) { Current.progress = it } }) {
    busy = true
    App.scope.launch {
      try {
        val s = open()
        Current.accountId = accountFor(s, listAccounts(App.db).filter { fits(it, s) })?.id
        Current.known = null
        Current.statement = s
        locked = null
        password = ""
      } catch (_: LockedStatement) {
        wrong = pass != null
        locked = uri
      } catch (e: StatementError) {
        dialog("Couldn’t read this statement", e.message)
      } catch (e: Exception) {
        Log.w("Statement", "can't read", e)
        dialog("Couldn’t read this statement", e.message ?: "The file couldn’t be opened (${e.javaClass.simpleName}).")
      } finally {
        busy = false
        Current.progress = null
      }
    }
  }
  LaunchedEffect(Current.waiting) {
    val files = Current.waiting ?: return@LaunchedEffect
    Current.waiting = null
    if (busy || Current.progress != null) return@LaunchedEffect
    Current.statement = null
    read(null) { statementOf(files) { Current.progress = it } }
  }
  fun choose() { App.scope.launch { pickDocument()?.let { wrong = false; read(it) } } }

  val s = Current.statement
  LaunchedEffect(accounts) {
    val known = Current.known ?: return@LaunchedEffect
    accounts?.find { s != null && fits(it, s) && it.id !in known }?.let { Current.accountId = it.id; Current.known = null }
  }
  Screen {
    val uri = locked
    val reading = Current.progress
    when {
      reading != null -> AiReading(reading)
      uri != null -> GlowHero("lock", theme.primary, "This PDF has a password", "Your bank’s email says what it is. It’s kept encrypted on this phone, for next month.") {
        val unlock = { if (password.isNotEmpty() && !busy) read(uri, password) }
        Field(
          "PDF password", password, { password = it; wrong = false }, error = if (wrong) "That password doesn’t open it" else null, keyboard = KeyboardType.Password,
          capitalization = KeyboardCapitalization.None, autoCorrect = false, visual = PasswordVisualTransformation(), imeAction = ImeAction.Done, onSubmit = unlock, autoFocus = true,
        )
        Button("Open", unlock, fullWidth = true, loading = busy, enabled = password.isNotEmpty() && !busy)
        Button("Cancel", { locked = null; password = "" }, variant = ButtonVariant.Secondary, fullWidth = true)
      }
      s == null -> Start(accounts.orEmpty(), busy, ::choose)
      else -> {
        val options = accounts.orEmpty().filter { fits(it, s) }
        FormSection("${if (s.card) "Card" else "Bank"} statement · ${dayMonth(s.start)} – ${dayMonth(s.end - 1)}", card = true) {
          if (options.isNotEmpty()) AccountPicker("Statement of", options, Current.accountId, { Current.accountId = it; Current.known = null })
          val picked = options.find { it.id == Current.accountId }
          val other = s.last4 != null && !picked?.last4.isNullOrEmpty() && picked?.last4?.takeLast(4) != s.last4
          if (other) Text("This statement is for an account ending ${s.last4}, not ${picked?.last4?.takeLast(4)}.", variant = Variant.Small, tone = Tone.Danger)
          if (accounts != null && (picked == null || other)) {
            val which = listOfNotNull(s.bank, if (s.card) "card" else "account", s.last4?.let { "ending $it" }).joinToString(" ")
            Text("${if (options.isEmpty()) "This" else "Not one of these? The"} $which isn’t in Pettagam yet. Add it with what the statement says already filled in, check it, and come back here.", variant = Variant.Small)
            Button("Create this ${if (s.card) "card" else "account"}", { Current.known = options.map { it.id }.toSet(); router.push("/account-form", *newAccountParams(s)) }, variant = if (options.isEmpty()) ButtonVariant.Primary else ButtonVariant.Secondary, fullWidth = true, icon = "plus")
          }
          if (s.problem != null) Text("${s.problem} Check each line before adding it.", variant = Variant.Small, tone = Tone.Warning)
        }
        Current.accountId?.let { Check(s, it) }
        Button("Choose another statement", { Current.statement = null; choose() }, variant = ButtonVariant.Secondary, fullWidth = true)
      }
    }
  }
}

/** The AI at work: what it has really done so far, not a guess at the time left. */
@Composable
private fun AiReading(p: ReadProgress) = WorkProgress(
  "ms:fact_check", if (p.done < p.total) "AI is reading your statement" else "Checking the totals",
  when {
    p.found > 0 -> "${p.found} payment${if (p.found == 1) "" else "s"} found so far"
    else -> "This can take a minute or two"
  } + if (p.total > 1) "\n${p.done} of ${p.total} parts read" else "",
  // Until something is back there's nothing to measure: the bar just runs.
  if (p.done == 0) null else p.done / p.total.toFloat(),
  listOf("Opened on this phone", "Finding every payment", "Checking them against the statement’s totals"), if (p.done < p.total) 1 else 2, "ms:receipt_long",
) { StatementScan() }

@Composable
private fun Start(accounts: List<Account>, busy: Boolean, choose: () -> Unit) {
  val ai = aiReady()
  GlowHero("ms:fact_check", theme.primary, "Check a statement", "Find payments that never made it here, and bring your balance back in line with the bank’s.") {
    Button(if (busy) "Opening…" else "Choose statement", choose, fullWidth = true, loading = busy, enabled = !busy)
    if (!ai) {
      Text("AI is off, so only HDFC statements in a layout Pettagam knows can be read. With AI on, it reads any bank’s.", variant = Variant.Small)
      Button("Turn on AI", { router.push("/settings/ai") }, variant = ButtonVariant.Secondary, fullWidth = true)
    }
  }
  val done = useLiveQuery(listOf("accounts", "transactions"), accounts.map { it.id }) { db -> accounts.mapNotNull { a -> getSetting(db, statementKey(a.id))?.toLongOrNull()?.let { a to it } } }.data.orEmpty()
  if (done.isNotEmpty()) FormSection("Checked", card = true) {
    for ((a, end) in done) ListRow(a.name, icon = "check", subtitle = "Matched the bank on ${dayMonth(end - 1)}")
  }
  FormSection("How it works", card = true) {
    Fact("ms:account_balance", "#1D6FE0", "Pick a bank or credit card statement: a PDF, or CSV from NetBanking.${if (ai) " A photo or scanned PDF works too." else ""}")
    if (ai) {
      Fact("ms:auto_awesome", "#7A5AF8", "Its text goes to your AI provider, on your key: dates, payees, amounts and balances. Account numbers, UPI IDs and your address are masked. The PDF and its password stay here. A photo or scanned page is sent as it is.")
      Fact("ms:calculate", "#12A150", "Pettagam checks the AI’s reading against the statement’s own totals, and tells you if they don’t agree.")
    } else Fact("ms:mobile", "#12A150", "It’s read on this phone, and not sent anywhere.")
    Fact("ms:visibility", "#C98A0B", "You pick what to add. Nothing is deleted by itself.")
    Fact("ms:search_insights", "#E4572E", "It also points out fees, double charges, price rises and new auto-debits.")
  }
}

/** Fees, double charges, price rises and new auto-debits. Waved away ones don't come back. */
@Composable
private fun WorthALook(s: Statement) {
  val found = useLiveQuery(listOf("transactions"), s) { findings(it, s) }.data ?: return
  var gone by remember { mutableStateOf<Set<String>?>(null) }
  LaunchedEffect(Unit) { gone = dismissedFindings(App.db) }
  val items = found.items.filter { it.key !in (gone ?: return) }
  if (items.isEmpty()) return
  FormSection("Worth a look · ${items.size}", card = true) {
    if (found.fees > 0 && items.any { it.kind == "fee" }) Reading("Fees and charges on this statement", moneyExact(found.fees), color = theme.danger)
    items.forEachIndexed { i, f ->
      if (i > 0) Divider()
      Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), Arrangement.spacedBy(12.dp)) {
        val (icon, tint) = when (f.kind) {
          "fee" -> "ms:receipt_long" to "#E4572E"
          "double" -> "ms:content_copy" to "#D6336C"
          "price" -> "ms:trending_up" to "#C98A0B"
          else -> "ms:autorenew" to "#1D6FE0"
        }
        IconTile(icon, color = hex(tint), size = 34)
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
          Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Text(f.title, Modifier.weight(1f), tone = Tone.Default, weight = 500, maxLines = 2)
            Text((if (f.kind == "price") "+" else "") + moneyExact(f.amount), weight = 600, tone = Tone.Default, tabular = true)
          }
          Text(f.detail, variant = Variant.Caption, tabular = true)
          Text(f.tip, variant = Variant.Small)
          Text("It’s fine, hide it", Modifier.tap("Hide ${f.title}") { gone = gone.orEmpty() + f.key; App.scope.launch { dismissFinding(App.db, f.key) } }.padding(vertical = 6.dp), Variant.Caption, weight = 500, tone = Tone.Primary)
        }
      }
    }
  }
}

@Composable
private fun Check(s: Statement, accountId: String) {
  val r: Review? = useLiveQuery(listOf("transactions", "accounts", "categories"), s to accountId) { review(it, s, accountId) }.data
  val names = useLiveQuery(listOf("categories")) { db -> listCategories(db).associate { it.id to it.name } }.data.orEmpty()
  // The person's own ticks; until then a line is ticked when the reading adds up and no other account seems to have it.
  var ticks by remember(s, accountId) { mutableStateOf(mapOf<String, Boolean>()) }
  var saving by remember { mutableStateOf(false) }
  if (r == null || r.account.id != accountId) return
  fun on(m: Missing) = ticks[m.candidate.hash] ?: (s.problem == null && m.elsewhere == null)
  val picked = r.missing.filter(::on)
  val gap = s.closing?.let { c -> r.balance?.let { c - it } }
  val after = gap?.let { it - picked.sumOf { m -> effect(r.account, m) } }
  val ok = gap != null && settled(gap, s.card)
  val lastDay = dayMonth(s.end - 1, false)

  val done = ok && r.missing.isEmpty() && s.problem == null
  LaunchedEffect(done, accountId) { if (done) setSetting(App.db, statementKey(accountId), s.end.toString()) }

  FormSection(if (s.card) "Owed on $lastDay" else "Balance on $lastDay", card = true) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
      Reading("Statement", s.closing?.let(::moneyExact) ?: "—", Modifier.weight(1f))
      Reading("Pettagam", r.balance?.let(::moneyExact) ?: "—", Modifier.weight(1f))
      Reading("Difference", gap?.let(::moneyExact) ?: "—", Modifier.weight(1f), if (gap == null) null else if (ok) theme.success else theme.danger)
    }
    Text(
      when {
        done -> "The balance matches, and all ${s.lines.size} lines are here."
        picked.isNotEmpty() && after != null -> "${r.matched} of ${s.lines.size} lines are already here. " + if (settled(after, s.card)) "Adding the ticked ones settles it." else "With the ticked ones added, it’s still off by ${moneyExact(after)}."
        else -> "${r.matched} of ${s.lines.size} lines are already here."
      },
      variant = Variant.Small, tone = if (done) Tone.Success else null,
    )
    val since = r.account.openingDate
    if (since != null && since > s.start) Text(
      if (r.balance == null) "This account’s balance starts on ${dateLabel(since)}, after this statement ends, so the closing balance can’t be checked. Entries you add here won’t change the balance."
      else "This account’s balance starts on ${dateLabel(since)}. Entries before that won’t change it.",
      variant = Variant.Small,
    )
  }

  WorthALook(s)

  if (r.missing.isNotEmpty()) FormSection("Missing here · ${r.missing.size}", card = true) {
    r.missing.forEachIndexed { i, m ->
      if (i > 0) Divider()
      val c = m.candidate
      val name = tidyName(c.merchant ?: "Cash withdrawal")
      val amount = (if (m.credit) "+" else "−") + moneyExact(c.amount)
      val what = when {
        m.elsewhere != null -> "Looks like one on ${m.elsewhere}"
        c.cardPayment -> "Card bill payment"
        c.atm -> "Moves to Cash"
        else -> names[c.categoryId] ?: "No category"
      }
      Row(
        Modifier.fillMaxWidth().pressable(0.985f, label = "$name, $amount, ${dayMonth(c.sms.date, false)}, $what", selected = on(m)) { ticks = ticks + (c.hash to !on(m)) }.padding(vertical = 8.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
      ) {
        Checkbox(on(m))
        Column(Modifier.weight(1f)) {
          Text(name, tone = Tone.Default, weight = 500, maxLines = 1)
          Text("${dayMonth(c.sms.date, false)} · $what", variant = Variant.Caption, tone = if (m.elsewhere != null) Tone.Warning else null, maxLines = 1)
        }
        Text(amount, weight = 500, tone = if (m.credit) Tone.Success else Tone.Default, tabular = true)
      }
    }
    Button("Add ${picked.size} ${if (picked.size == 1) "entry" else "entries"}", {
      saving = true
      App.scope.launch {
        try {
          val n = importCandidates(App.db, picked.map { it.candidate })
          haptic.success()
          toast.success("$n ${if (n == 1) "entry" else "entries"} added")
        } catch (_: Exception) {
          haptic.error()
          toast.error("Couldn’t add them", "Try again: the ones already added are matched, not added twice.")
        } finally {
          saving = false
        }
      }
    }, fullWidth = true, loading = saving, enabled = picked.isNotEmpty() && !saving)
  }

  if (r.extra.isNotEmpty()) FormSection("Here, but not on the statement · ${r.extra.size}", card = true) {
    Text("Entered twice, on the wrong account, or still on its way to the bank. Tap one to check it.", variant = Variant.Small)
    r.extra.forEachIndexed { i, t ->
      if (i > 0) Divider()
      ListRow(tidyName(t.merchant ?: names[t.categoryId] ?: if (t.type == "transfer") "Transfer" else "Entry"), subtitle = dayMonth(t.date, false), right = moneyExact(t.amount), onPress = { router.push("/transaction-form", "id" to t.id) })
    }
  }

  if (gap != null && !ok && r.missing.isEmpty() && s.problem == null) FormSection("Still off by ${moneyExact(gap)}", card = true) {
    Text(
      if (r.extra.isEmpty()) "Every line matches, so the starting balance you gave this account is what’s off." else "Check the entries above first. If they’re right, the starting balance you gave this account is what’s off.",
      variant = Variant.Small,
    )
    Button("Correct the starting balance", {
      dialog(
        "Correct the starting balance?", "${r.account.name} starts at ${moneyExact(r.account.openingBalance)}. It becomes ${moneyExact(r.account.openingBalance + gap)}, so the balance on $lastDay is ${moneyExact(r.balance!! + gap)}. No entry changes.",
        listOf(DialogButton("Cancel", "cancel"), DialogButton("Correct it") { App.scope.launch { correctOpening(App.db, r.account, gap) } }),
      )
    }, variant = ButtonVariant.Secondary, fullWidth = true)
  }
}
