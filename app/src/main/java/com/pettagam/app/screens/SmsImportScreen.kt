package com.pettagam.app.screens

import com.pettagam.app.components.AlertEditor
import com.pettagam.app.mail.ScannedMail
import com.pettagam.app.components.ScannedMails
import kotlinx.coroutines.delay
import androidx.compose.runtime.produceState
import android.os.SystemClock
import kotlinx.coroutines.Job
import com.pettagam.app.mail.MailProgress
import com.pettagam.app.components.WorkProgress
import com.pettagam.app.mail.scanMail
import com.pettagam.app.mail.describeMailError
import com.pettagam.app.mail.MAIL_LIMIT
import com.pettagam.app.mail.MAIL_CURSOR
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pettagam.app.App
import com.pettagam.app.ai.aiReady
import com.pettagam.app.ai.aiSmsReady
import com.pettagam.app.components.Icon
import com.pettagam.app.components.categoryIcon
import com.pettagam.app.db.getSetting
import com.pettagam.app.db.listAccounts
import com.pettagam.app.db.listCategories
import com.pettagam.app.db.useLiveQuery
import com.pettagam.app.lib.dateLabel
import com.pettagam.app.lib.dayLabel
import com.pettagam.app.lib.haptic
import com.pettagam.app.lib.money
import com.pettagam.app.lib.parseDate
import com.pettagam.app.nav.Params
import com.pettagam.app.nav.StackOptions
import com.pettagam.app.nav.router
import com.pettagam.app.sms.Range
import com.pettagam.app.sms.RawSms
import com.pettagam.app.sms.SmsCandidate
import com.pettagam.app.sms.advanceSmsCursor
import com.pettagam.app.sms.buildCandidates
import com.pettagam.app.sms.earlierNotices
import com.pettagam.app.sms.importCandidates
import com.pettagam.app.sms.periodRange
import com.pettagam.app.sms.rangeLabel
import com.pettagam.app.sms.readInbox
import com.pettagam.app.sms.rememberSmsPermission
import com.pettagam.app.sms.timeLabel
import com.pettagam.app.theme.hex
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.Card
import com.pettagam.app.ui.CardVariant
import com.pettagam.app.ui.Checkbox
import com.pettagam.app.ui.DateField
import com.pettagam.app.ui.Divider
import com.pettagam.app.ui.GroupLabel
import com.pettagam.app.ui.IconTile
import com.pettagam.app.ui.ListRow
import com.pettagam.app.ui.RadiusCard
import com.pettagam.app.ui.RadiusInput
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.Sheet
import com.pettagam.app.ui.Size
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.dialog
import com.pettagam.app.ui.pressable
import com.pettagam.app.ui.rememberSheetRef
import com.pettagam.app.ui.tap
import com.pettagam.app.ui.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

// shortcut: newest 3000 messages per scan; a busy inbox over a long range is cut short (we say so).
private const val LIMIT = 3000

private val PERIODS = listOf(
  "7" to "Last 7 days",
  "30" to "Last 30 days",
  "month" to "This month",
  "lastMonth" to "Last month",
  "90" to "Last 3 months",
  "custom" to "Custom dates",
)

/** `mails`: every email read. `fresh`: the hashes of alerts that turned into entries to review. */
private class Scanned(val range: Range, val inbox: List<RawSms>, val mails: List<ScannedMail> = emptyList(), val fresh: Set<String> = emptySet(), val deleted: Set<String> = emptySet())

/** Bank SMS, or with `from=gmail` bank emails: the same periods and review, whichever way the alerts came. */
@Composable
fun SmsImportScreen(p: Params) {
  val mail = p["from"] == "gmail"
  val cursorKey = if (mail) MAIL_CURSOR else "sms_cursor"
  val accounts = useLiveQuery(listOf("accounts")) { db -> listAccounts(db) }.data
  val categories = useLiveQuery(listOf("categories")) { db -> listCategories(db) }.data
  // Emails never go to the AI.
  val aiOn = aiReady() && !mail
  val ai = aiSmsReady() && !mail
  val scope = rememberCoroutineScope()

  var cursor by remember { mutableStateOf(0L) }
  var period by rememberSaveable { mutableStateOf("30") }
  var from by rememberSaveable { mutableStateOf("") }
  var to by rememberSaveable { mutableStateOf("") }
  var scanned by remember { mutableStateOf<Scanned?>(null) }
  var items by remember { mutableStateOf<List<SmsCandidate>?>(null) }
  var busy by remember { mutableStateOf(false) }
  var editing by remember { mutableStateOf<String?>(null) }
  var progress by remember { mutableStateOf(MailProgress()) }
  var job by remember { mutableStateOf<Job?>(null) }
  val sheet = rememberSheetRef()

  // Default to "since last import" once there has been one.
  LaunchedEffect(Unit) {
    App.dbReady.await()
    val c = getSetting(App.db, cursorKey)?.toLongOrNull() ?: 0
    cursor = c
    if (c > 0) period = "new"
  }

  val now = remember { System.currentTimeMillis() } // labels; the scan itself reads the clock again
  val range = periodRange(period, now, cursor, parseDate(from), parseDate(to))

  val askSms = rememberSmsPermission { ok ->
    if (!ok) {
      busy = false
      dialog("Permission needed", "Allow SMS access in system settings to import bank alerts.")
      return@rememberSmsPermission
    }
    val r = periodRange(period, System.currentTimeMillis(), cursor, parseDate(from), parseDate(to))
    if (r == null) {
      busy = false
      return@rememberSmsPermission
    }
    job = scope.launch {
      try {
        val inbox = readInbox(r.from, LIMIT, r.to)
        if (inbox.size >= LIMIT) toast.info("Read the newest $LIMIT messages. Pick a shorter range to reach older ones.")
        items = buildCandidates(App.db, inbox + earlierNotices(r.from), withDeleted = true)
        scanned = Scanned(r, inbox)
        haptic.light()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        dialog("Could not read SMS", e.toString())
      } finally {
        if (job === coroutineContext[Job]) busy = false // a stopped scan winding down mustn't end the next one
      }
    }
  }

  fun scanGmail() {
    val r = periodRange(period, System.currentTimeMillis(), cursor, parseDate(from), parseDate(to)) ?: return
    progress = MailProgress()
    job = scope.launch {
      try {
        val found = scanMail(App.db, r.from, r.to) { progress = it }
        if (found.capped) toast.info("Read the newest $MAIL_LIMIT emails. Pick a shorter range to reach older ones.")
        val read = buildCandidates(App.db, found.alerts, ai = false, withDeleted = true)
        val (deleted, fresh) = read.partition { it.deleted }
        items = read
        scanned = Scanned(r, found.alerts, found.mails, fresh.map { it.hash }.toSet(), deleted.map { it.hash }.toSet())
        haptic.light()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        haptic.error()
        dialog("Couldn’t read Gmail", describeMailError(e))
      } finally {
        if (job === coroutineContext[Job]) busy = false // a stopped scan winding down mustn't end the next one
      }
    }
  }

  fun scan() {
    if (busy || periodRange(period, System.currentTimeMillis(), cursor, parseDate(from), parseDate(to)) == null) return
    busy = true
    if (mail) scanGmail() else askSms()
  }

  fun update(hash: String, patch: (SmsCandidate) -> SmsCandidate) {
    items = items?.map { if (it.hash == hash) patch(it) else it }
  }

  // Picking the account for one alert also fills the others that quote the same unknown digits
  // (several ATM withdrawals on one debit card); the digits are remembered on import.
  fun pickAccount(item: SmsCandidate, accountId: String) {
    items = items?.map {
      if (it.hash == item.hash || (!item.last4.isNullOrEmpty() && it.last4 == item.last4 && it.accountId == null && !it.deleted)) it.copy(accountId = accountId, selected = true) else it
    }
  }

  fun open(c: SmsCandidate) {
    editing = c.hash
    sheet.present()
  }

  fun toggle(c: SmsCandidate, v: Boolean) = if (v && c.accountId == null) open(c) else update(c.hash) { it.copy(selected = v) }

  val list = items
  // Deleted ones are in the list, marked, but not counted as found, and "Select all" leaves them alone.
  val live = list?.filter { !it.deleted } ?: emptyList()
  val ready = live.filter { it.accountId != null }
  val chosen = list?.filter { it.selected && it.accountId != null } ?: emptyList()
  val needAccount = live.size - ready.size
  val allOn = ready.isNotEmpty() && ready.all { it.selected }
  var totalIn = 0.0
  var totalOut = 0.0
  for (c in chosen) if (!c.atm) { if (c.type == "income") totalIn += c.amount else totalOut += c.amount }

  val days = remember(list) {
    val groups = linkedMapOf<String, MutableList<SmsCandidate>>()
    for (c in list ?: emptyList()) groups.getOrPut(dayLabel(c.sms.date)) { mutableListOf() } += c
    groups.toList()
  }

  fun doImport() {
    if (list == null || chosen.isEmpty() || busy) return // a second tap before recomposition would import twice
    busy = true
    scope.launch {
      try {
        val n = importCandidates(App.db, chosen)
        scanned?.let { advanceSmsCursor(App.db, it.inbox, it.range.from, cursorKey) }
        haptic.success()
        toast.success("$n transaction${if (n == 1) "" else "s"} added")
        router.back()
      } finally {
        busy = false
      }
    }
  }

  val current = list?.find { it.hash == editing }
  val reviewing = list != null

  StackOptions(title = if (reviewing) "Review" else if (mail) "Import from Gmail" else "Import from SMS")

  Screen(
    footer = {
      if (list == null) {
        if (busy) Button("Stop", { job?.cancel(); busy = false }, variant = ButtonVariant.Secondary, size = ButtonSize.Lg, fullWidth = true)
        else Button(if (mail) "Scan emails" else "Scan messages", { scan() }, icon = "search", enabled = range != null, size = ButtonSize.Lg, fullWidth = true)
      } else if (list.isNotEmpty()) {
        Button(
          if (chosen.isNotEmpty()) "Import ${chosen.size} transaction${if (chosen.size == 1) "" else "s"}" else "Select transactions to import",
          { doImport() }, icon = "check", loading = busy, enabled = chosen.isNotEmpty(), size = ButtonSize.Lg, fullWidth = true,
        )
      } else {
        Button("Try another period", { items = null }, variant = ButtonVariant.Secondary, size = ButtonSize.Lg, fullWidth = true)
      }
    },
  ) {
    if (list == null && busy) {
      val (done, total, resumesAt) = progress
      val pause by produceState(0L, resumesAt) {
        while (resumesAt > 0) {
          value = ((resumesAt - SystemClock.elapsedRealtime()) / 1000 + 1).coerceAtLeast(0)
          delay(500)
        }
        value = 0
      }
      if (mail) WorkProgress(
        "ms:mark_email_read", if (total == 0) "Looking for bank emails" else if (done < total) "Reading your bank emails" else "Almost there",
        when {
          total == 0 -> "Only from the banks on your accounts"
          pause > 0 -> "$done of $total · more in $pause s\nGmail allows around 100 emails a minute"
          progress.minutesLeft > 0 -> "$done of $total · about ${progress.minutesLeft + 1} minutes left\nGmail allows around 100 emails a minute"
          else -> "$done of $total"
        },
        if (total > 0) done / total.toFloat() else null,
        listOf("Finding emails from your banks", "Reading what was paid, and where", "Leaving out what you already have"), if (total == 0) 0 else if (done < total) 1 else 2, "ms:mail",
      ) else WorkProgress(
        "search", "Reading your messages", if (ai) "AI is helping with the ones the rules can’t read" else "On this phone only", null,
        listOf("Finding payments and matching accounts"), 0, "sms",
      )
    } else if (list == null) {
      // Intro
      Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        IconTile(if (mail) "ms:mail" else "sms", "brass", size = 56)
        Text(if (mail) "Bring in your bank emails" else "Bring in your bank alerts", variant = Variant.Title, px = 22, align = TextAlign.Center)
        Text(
          if (mail) "We read payment emails from your own banks and turn them into entries you can check before saving."
          else "We read bank, card and UPI messages on this phone and turn them into entries you can check before saving.",
          variant = Variant.Muted, align = TextAlign.Center,
        )
      }

      Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        GroupLabel(if (mail) "Which emails?" else "Which messages?")
        if (cursor > 0) {
          PeriodTile("New since last import", "After ${dateLabel(cursor)}", period == "new", { period = "new" }, Modifier.fillMaxWidth(), wide = true, icon = "sync")
        }
        for (pair in PERIODS.chunked(2)) {
          Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
            for ((id, label) in pair) {
              val r = periodRange(id, now, cursor)
              PeriodTile(label, if (id == "custom") "Choose from and to" else if (r != null) rangeLabel(r, now) else "", period == id, { period = id }, Modifier.weight(1f).fillMaxHeight())
            }
          }
        }
        if (period == "custom") {
          Card {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
              DateField("From", from, { from = it }, Modifier.weight(1f))
              DateField("To", to, { to = it }, Modifier.weight(1f))
            }
          }
        }
        if (period == "custom" && from.isNotEmpty() && to.isNotEmpty() && range == null) {
          Text("The “From” date must be on or before “To”, and not in the future.", Modifier.padding(horizontal = 4.dp), Variant.Small, tone = Tone.Danger)
        }
      }

      Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), Arrangement.spacedBy(10.dp), Alignment.Top) {
        Icon("lock", 16, theme.fgMuted)
        Text(
          (if (mail) "Emails go from Gmail straight to this phone, and never to the AI. Only the entries you import are saved." else "Messages stay on this phone; only the entries you import are saved.") +
            if (ai) " With AI on, alerts the rules can’t read go to your AI provider with names, account digits, UPI IDs and balances masked." else "",
          Modifier.weight(1f), Variant.Small,
        )
      }

      if (accounts != null && accounts.isNotEmpty() && accounts.all { it.last4.isNullOrEmpty() }) {
        Card(variant = CardVariant.Brass) {
          Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.Top) {
            Icon("bulb", 18, theme.primary)
            Text("Add the last 4 digits to your accounts and cards so alerts match them automatically.", Modifier.weight(1f), Variant.Small, tone = Tone.Default)
          }
        }
      }
    } else {
      // Summary
      Card(gap = 12.dp) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
          Text(scanned?.let { rangeLabel(it.range, now) } ?: "Pasted messages", variant = Variant.Eyebrow)
          Text("Change", Modifier.tap { items = null }, Variant.Small, weight = 500, tone = Tone.Primary)
        }
        Text(if (live.isEmpty()) "Nothing new" else "${live.size} transaction${if (live.size == 1) "" else "s"} found", variant = Variant.Title, px = 22)
        if (live.isNotEmpty()) {
          Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Stat("Money out", money(totalOut))
            Stat("Money in", money(totalIn), success = true)
          }
          Divider()
          Row(
            Modifier.fillMaxWidth().tap { items = items?.map { if (it.accountId != null && !it.deleted) it.copy(selected = !allOn) else it } },
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
          ) {
            Checkbox(allOn, { v -> items = items?.map { if (it.accountId != null && !it.deleted) it.copy(selected = v) else it } }, label = "Select all")
            Text("Select all", Modifier.weight(1f))
            Text("${ready.count { it.selected }} of ${live.size} selected", variant = Variant.Small, tabular = true)
          }
        } else {
          Text("No bank alerts in this period, or they’re already imported.", variant = Variant.Muted)
        }
        val gone = list.size - live.size
        if (gone > 0) Text("$gone you deleted before ${if (gone == 1) "is" else "are"} in the list too. Tick ${if (gone == 1) "it" else "one"} to add it back.", variant = Variant.Small)
      }

      scanned?.takeIf { it.mails.isNotEmpty() }?.let { ScannedMails(it.mails, it.fresh, it.deleted) }

      if (needAccount > 0) {
        Card(variant = CardVariant.Brass) {
          Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.Top) {
            Icon("card", 18, theme.primary)
            Text(
              "$needAccount alert${if (needAccount == 1) "" else "s"} didn’t match an account. Tap one to choose; others with the same card digits follow.",
              Modifier.weight(1f), Variant.Small, tone = Tone.Default,
            )
          }
        }
      }

      for ((day, group) in days) {
        key(day) {
          Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
            GroupLabel(day)
            Card(padded = false, gap = 0.dp) {
              Column(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                group.forEachIndexed { i, c ->
                  key(c.hash) {
                    val acc = accounts?.find { it.id == c.accountId }
                    val cat = categories?.find { it.id == c.categoryId }
                    val income = c.type == "income" && !c.atm
                    if (i > 0) Divider(Modifier.padding(start = 72.dp))
                    ListRow(
                      title = c.merchant ?: if (c.atm) "Cash withdrawal" else if (income) "Money received" else "Payment",
                      onPress = { open(c) },
                      leading = {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                          Checkbox(
                            c.selected && acc != null, { v -> toggle(c, v) },
                            label = "Import ${c.merchant ?: if (income) "credit" else "debit"} of ${money(c.amount, true)}",
                          )
                          IconTile(
                            if (c.atm) "transfer" else categoryIcon(cat?.name, c.type, cat?.icon),
                            color = if (c.atm) null else cat?.color?.let { hex(it) },
                          )
                        }
                      },
                      subtitle = if (acc != null && c.deleted) (if (c.selected) "Will be added back" else "You deleted this · tick to add back") else if (acc != null && c.announced) "${acc.name} · Announced only: check it was paid" else if (acc != null) listOfNotNull(acc.name, if (c.atm) "to Cash" else if (c.paysCardId != null) "Card bill" else cat?.name ?: "No category", if (c.ai) "read by AI" else null).joinToString(" · ")
                      else "Choose account${if (!c.last4.isNullOrEmpty()) " for ••${c.last4}" else ""}",
                      subtitleColor = if (acc == null) theme.primary else if (c.deleted || c.announced) theme.warningFg else null,
                      right = "${if (c.atm) "" else if (income) "+" else "−"}${money(c.amount, true)}",
                      rightColor = if (income) theme.success else null,
                      rightSub = timeLabel(c.sms.date),
                    )
                    // No account matched: what it says is what tells you which one, or that it isn't a payment at all.
                    if (acc == null) Text(c.sms.body.trim(), Modifier.tap { open(c) }.padding(bottom = 12.dp), Variant.Small, maxLines = 4)
                  }
                }
              }
            }
          }
        }
      }
    }
  }

  // Editor for one alert
  Sheet(
    sheet, scrollable = true, full = true,
    footer = {
      val c = current
      if (c != null) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        Button("Leave out", { update(c.hash) { it.copy(selected = false) }; sheet.dismiss() }, Modifier.weight(1f), variant = ButtonVariant.Secondary, size = ButtonSize.Lg)
        Button(
          if (c.accountId == null) "Pick an account" else if (c.deleted) "Add back" else "Include", { update(c.hash) { it.copy(selected = true) }; sheet.dismiss() },
          Modifier.weight(1.6f), size = ButtonSize.Lg, icon = "check", enabled = c.accountId != null,
        )
      }
    },
  ) {
    val c = current ?: return@Sheet
    AlertEditor(c, accounts ?: emptyList(), categories ?: emptyList(), { patch -> update(c.hash, patch) }, { pickAccount(c, it) }, ai = aiOn)
  }
}

@Composable
private fun PeriodTile(label: String, detail: String, active: Boolean, onPress: () -> Unit, modifier: Modifier, wide: Boolean = false, icon: String? = null) {
  val shape = RadiusCard
  val m = modifier
    .pressable(0.97f, role = Role.RadioButton, selected = active) {
      if (!active) haptic.selection()
      onPress()
    }
    .defaultMinSize(minHeight = 64.dp)
    .background(if (active) theme.primarySoft else theme.surface, shape)
    .border(1.dp, if (active) theme.primary else theme.line, shape)
    .padding(horizontal = 14.dp, vertical = 10.dp)
  Row(m, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    if (icon != null) Icon(icon, 20, theme.primary)
    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
      Text(label, weight = 500, color = if (active) theme.primaryFg else null)
      if (detail.isNotEmpty()) Text(detail, variant = Variant.Caption, tabular = true)
    }
    if (wide && active) Icon("check", 18, theme.primary)
  }
}

@Composable
private fun RowScope.Stat(label: String, value: String, success: Boolean = false) {
  Column(Modifier.weight(1f).background(theme.fill, RadiusInput).padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(2.dp)) {
    Text(label, variant = Variant.Caption)
    Text(value, weight = 600, tabular = true, size = Size.Lg, color = if (success) theme.success else null)
  }
}
