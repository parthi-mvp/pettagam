package com.pettagam.app.screens

import java.math.BigDecimal
import android.net.Uri
import android.util.Log
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.pettagam.app.ai.Attachment
import com.pettagam.app.ai.MAX_PICTURES
import com.pettagam.app.ai.pickDocument
import com.pettagam.app.ai.paymentsJson
import com.pettagam.app.ai.pickPhotos
import com.pettagam.app.lib.infoJson
import com.pettagam.app.ai.readAttachment
import com.pettagam.app.ai.takePhoto
import com.pettagam.app.statement.LockedStatement
import com.pettagam.app.ui.Field
import com.pettagam.app.ui.OptionRow
import com.pettagam.app.ai.EntryDraft
import com.pettagam.app.ai.saveDraft
import com.pettagam.app.ai.undoDraft
import com.pettagam.app.budget.budgetAlert
import com.pettagam.app.components.DraftCard
import com.pettagam.app.lib.toInputDate
import com.pettagam.app.ui.toast
import com.pettagam.app.ai.Suggestion
import com.pettagam.app.components.AnswerCardView
import com.pettagam.app.components.IdeaChips
import com.pettagam.app.ui.glowEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import com.pettagam.app.ai.greeting
import com.pettagam.app.ai.suggestions
import com.pettagam.app.components.VoiceAura
import com.pettagam.app.components.VoiceOrb
import com.pettagam.app.db.useLiveQuery
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.rememberUpdatedState
import com.pettagam.app.ai.Chat
import com.pettagam.app.ai.ChatStore
import com.pettagam.app.ai.ChatTurn
import com.pettagam.app.ai.Report
import com.pettagam.app.ai.converse
import com.pettagam.app.ai.useAi
import com.pettagam.app.components.ReportCard
import com.pettagam.app.components.SpokenReply
import com.pettagam.app.components.VoiceBar
import com.pettagam.app.lib.dayLabel
import com.pettagam.app.ui.DialogButton
import com.pettagam.app.ui.IconButton
import com.pettagam.app.ui.ListRow
import com.pettagam.app.ui.Sheet
import com.pettagam.app.ui.SheetRef
import com.pettagam.app.ui.dialog
import com.pettagam.app.ui.rememberSheetRef
import kotlinx.coroutines.Job
import java.io.IOException
import java.util.UUID
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.pettagam.app.App
import com.pettagam.app.ai.aiReady
import com.pettagam.app.components.Icon
import com.pettagam.app.lib.haptic
import com.pettagam.app.nav.Params
import com.pettagam.app.nav.StackOptions
import com.pettagam.app.nav.router
import com.pettagam.app.theme.Duration
import com.pettagam.app.theme.EASE_OUT
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.Divider
import com.pettagam.app.ui.IconTile
import com.pettagam.app.ui.RadiusCard
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.TextInput
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.pressable
import com.pettagam.app.ui.tap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val FAST = 180

/** Reanimated's FadeIn / FadeInDown: fade (and drop in from 25 above) after `delayMs`. */
@Composable
private fun Entering(modifier: Modifier = Modifier, ms: Int = Duration.ENTER, delayMs: Int = 0, down: Boolean = true, content: @Composable () -> Unit) {
  val p = remember { Animatable(0f) }
  LaunchedEffect(Unit) {
    delay(delayMs.toLong())
    p.animateTo(1f, tween(ms, easing = EASE_OUT))
  }
  Box(modifier.graphicsLayer { alpha = p.value; if (down) translationY = (1f - p.value) * -25.dp.toPx() }) { content() }
}

/** The newest entry still waiting to be saved has been corrected: it can no longer be saved. */
private fun dropLastDraft(turns: List<ChatTurn>): List<ChatTurn> {
  val last = turns.flatMap { it.drafts }.lastOrNull { it.open } ?: return turns
  return turns.map { t -> t.copy(drafts = t.drafts.map { if (it.id == last.id) it.copy(status = "replaced") else it }) }
}

@Composable
fun AskScreen(p: Params) {
  val ai = aiReady()
  var chatId by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
  var turns by remember { mutableStateOf<List<ChatTurn>>(emptyList()) }
  var q by rememberSaveable { mutableStateOf("") }
  var voice by remember { mutableStateOf(false) } // only ever started by a tap, never by opening or restoring the screen
  var job by remember { mutableStateOf<Job?>(null) }
  var step by remember { mutableStateOf<String?>(null) }
  var error by remember { mutableStateOf<String?>(null) }
  var reply by remember { mutableStateOf<SpokenReply?>(null) }
  val busy = job != null
  val scroll = rememberScrollState()
  val scope = rememberCoroutineScope()
  val history = rememberSheetRef()
  val attachSheet = rememberSheetRef()
  val passwordSheet = rememberSheetRef()
  var files by remember { mutableStateOf<List<Attachment>>(emptyList()) } // going along with the next question
  var opening by remember { mutableStateOf(false) }
  var locked by remember { mutableStateOf<Uri?>(null) }
  var wrongPassword by remember { mutableStateOf(false) }
  val pendingPick = remember { arrayOfNulls<String>(1) }

  // Back from a report (or a recreated screen): the chat is on disk, saved after every answer.
  LaunchedEffect(Unit) { if (turns.isEmpty()) ChatStore.load(chatId)?.let { if (turns.isEmpty()) turns = it.turns } }

  /** Answer the last user turn of `asked`. On failure the question stays, with a retry. */
  fun answer(asked: List<ChatTurn>, spoken: Boolean = false, byVoice: Boolean = false) {
    error = null
    step = "Thinking…"
    val id = chatId
    job = scope.launch {
      try {
        var corrects = false
        val turn = converse(App.db, asked, spoken, onCorrects = { corrects = true }) { step = it }
        // `turns`, not `asked`: an entry may have been saved from its card while this was being answered.
        if (corrects) turns = dropLastDraft(turns)
        turns = turns + turn
        val now = turns
        val title = asked.first { it.role == "user" }.text.take(80)
        // On the app's scope: leaving the screen now must not lose the answer.
        App.scope.launch { runCatching { ChatStore.save(Chat(id, title, System.currentTimeMillis(), now)) } }
        if (byVoice) reply = SpokenReply((reply?.id ?: 0) + 1, turn.text)
        haptic.light()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        haptic.error()
        error = if (e is IOException) "Couldn’t reach the AI. Check your internet connection." else e.message ?: e.toString()
      } finally {
        job = null
        step = null
      }
    }
  }

  /** Change one prepared entry's state here and on disk. */
  fun mark(d: EntryDraft, status: String) {
    turns = turns.map { t -> if (t.drafts.none { it.id == d.id }) t else t.copy(drafts = t.drafts.map { if (it.id == d.id) it.copy(status = status) else it }) }
    val (id, now) = chatId to turns
    if (status != "saving") App.scope.launch { runCatching { ChatStore.save(Chat(id, now.first { it.role == "user" }.text.take(80), System.currentTimeMillis(), now)) } }
  }

  fun saveEntries(all: List<EntryDraft>) {
    val ds = all.filter { it.open }
    ds.forEach { mark(it, "saving") }
    App.scope.launch {
      for (d in ds) try {
        saveDraft(App.db, d)
        mark(d, "saved")
        haptic.success()
        val alert = if (d.type == "expense") runCatching { budgetAlert(App.db, d.date, d.categoryId, null, d.amount) }.getOrNull() else null
        if (alert != null) toast.warning("Saved", alert.text)
      } catch (e: Exception) {
        mark(d, "new")
        haptic.error()
        toast.error("Couldn’t save it", e.message)
      }
    }
  }

  fun undoEntry(d: EntryDraft) {
    App.scope.launch {
      runCatching { undoDraft(App.db, d) }.onSuccess { mark(d, "undone"); haptic.light() }.onFailure { toast.error("Couldn’t undo it", it.message) }
    }
  }

  fun editEntry(d: EntryDraft) {
    mark(d, "edited")
    val plain = { n: Double? -> n?.let { BigDecimal.valueOf(it).stripTrailingZeros().toPlainString() } }
    val f = d.fields
    when (d.type) {
      "account" -> return router.push(
        "/account-form", "type" to f["type"], "name" to d.title, "institution" to f["institution"], "last4" to f["last4"], "cardLast4" to f["card_last4"], "opening" to plain(d.amount), "since" to toInputDate(f["since"]?.toLongOrNull()), "limit" to f["limit"],
        "billingDay" to f["statement_day"], "dueDay" to f["due_day"], "rate" to f["rate"], "emi" to f["emi"], "network" to f["network"], "notes" to d.note,
      )
      "budget" -> return router.push("/budget-form", "id" to f["budget_id"], "amount" to plain(d.amount), "categoryId" to d.categoryId, "overall" to if (d.categoryId == null) "1" else null)
      "goal" -> return router.push(
        "/goal-form", "name" to d.title, "target" to plain(d.amount), "date" to toInputDate(f["by"]?.toLongOrNull()), "saved" to f["saved"], "accountId" to d.accountId, "notes" to d.note,
      )
    }
    d.create?.let { c ->
      return router.push(
        "/investment-form", "type" to c.type, "name" to d.investmentName, "institution" to c.institution, "invested" to plain(d.amount), "quantity" to plain(d.units), "rate" to plain(c.rate),
        "start" to toInputDate(d.date), "maturity" to toInputDate(c.maturity), "payout" to c.payout, "planAmount" to plain(c.regular), "planEvery" to c.every.toString(), "planNext" to toInputDate(c.next),
        "planLast" to toInputDate(c.last), "maturityAmount" to plain(c.maturityAmount), "incomeAmount" to plain(c.income?.amount), "incomeEvery" to c.income?.every?.toString(), "incomeNext" to toInputDate(c.income?.next), "info" to infoJson(c.info).toString(), "payments" to paymentsJson(c.payments).toString(), "payouts" to paymentsJson(c.payouts).toString(),
        "purity" to c.purity, "taxSaver" to if (c.taxSaver) "1" else null, "accountId" to d.accountId, "notes" to d.note,
      )
    }
    router.push(
      "/transaction-form", "type" to d.type, "amount" to BigDecimal.valueOf(d.amount).stripTrailingZeros().toPlainString(), "accountId" to d.accountId, "toAccountId" to d.toId, "categoryId" to d.categoryId,
      "date" to toInputDate(d.date), "merchant" to d.merchant, "note" to d.note,
    )
  }

  fun attach(read: suspend () -> List<Attachment>) {
    if (opening) return
    opening = true
    scope.launch {
      try {
        val more = read()
        if ((files + more).sumOf { it.pictures.size } > MAX_PICTURES) toast.error("Up to $MAX_PICTURES pictures at a time", "Send these first, then add the rest.") else files = files + more
      } catch (e: CancellationException) {
        throw e
      } catch (e: LockedStatement) {
        passwordSheet.present()
      } catch (e: Exception) {
        Log.w("Ask", "can't open the file", e)
        haptic.error()
        dialog("Couldn’t open this file", e.message ?: "It couldn’t be read (${e.javaClass.simpleName}).")
      } finally {
        opening = false
      }
    }
  }

  fun openFile(uri: Uri, password: String? = null) = attach {
    try {
      listOf(readAttachment(uri, password)).also { locked = null; passwordSheet.dismiss() }
    } catch (e: LockedStatement) {
      wrongPassword = password != null
      locked = uri
      throw e
    }
  }

  // The camera or picker opens once the sheet has closed, so the two don't collide.
  fun onAttachSheetClosed() {
    val what = pendingPick[0] ?: return
    pendingPick[0] = null
    if (what == "file") scope.launch { runCatching { pickDocument() }.getOrNull()?.let { openFile(it) } }
    else attach { if (what == "camera") listOfNotNull(takePhoto()) else pickPhotos().map { readAttachment(it) } }
  }

  fun send(text: String, spoken: Boolean = false, byVoice: Boolean = false) {
    val question = text.trim().ifEmpty { if (files.isNotEmpty()) "Add what’s in this" else "" }
    if (question.isEmpty() || busy || opening) return
    val asked = turns.dropLastWhile { it.role == "user" } + ChatTurn("user", question, files = files.map { it.name }, attached = files) // an unanswered question is replaced
    turns = asked
    q = ""
    files = emptyList()
    answer(asked, spoken, byVoice)
  }

  fun talk() {
    error = null // or it would close the bar it opens
    voice = true
  }

  fun open(id: String, t: List<ChatTurn>) {
    job?.cancel()
    chatId = id
    turns = t
    files = emptyList()
    error = null
    reply = null
  }

  val actions: @Composable () -> Unit = {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
      if (turns.isNotEmpty()) IconButton("plus", "New chat", { haptic.selection(); open(UUID.randomUUID().toString(), emptyList()) })
      IconButton("ms:history", "Past chats", { history.present() })
    }
  }
  val latest = rememberUpdatedState(actions)
  val header = remember { @Composable { latest.value() } }
  StackOptions(title = "Ask your money", headerRight = if (ai) header else null)

  if (!ai) {
    Column(Modifier.fillMaxSize().background(theme.canvas).padding(horizontal = 32.dp), Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
      IconTile("bulb", "brass", size = 64)
      Text("Ask about your money", variant = Variant.Title, px = 22, align = TextAlign.Center)
      Text("Turn on the AI assistant and add your API key to talk about your spending, savings and goals.", variant = Variant.Muted, align = TextAlign.Center)
      Button("Open AI settings", { router.push("/settings/ai") }, Modifier.padding(top = 8.dp), variant = ButtonVariant.Secondary)
    }
    return
  }

  HistorySheet(history, chatId) { id, t -> open(id, t) }

  Sheet(attachSheet, "Add a photo or file", "The AI reads it and prepares the accounts, investments or entries. You check them before anything is saved.", onDismiss = { onAttachSheetClosed() }) {
    val go = { what: String -> pendingPick[0] = what; attachSheet.dismiss() }
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
      OptionRow("Take a photo", { go("camera") }, subtitle = "A bill, FD receipt, passbook or policy") { IconTile("camera", size = 40) }
      OptionRow("Choose photos", { go("photos") }, subtitle = "Photos or screenshots, up to $MAX_PICTURES") { IconTile("image", size = 40) }
      OptionRow("Choose a file", { go("file") }, subtitle = "PDF, CSV or picture: statements, fund reports") { IconTile("ms:description", size = 40) }
      Text("Photos and scanned pages go to your AI provider as they are, with any names and numbers on them. From other files, account numbers, PANs and emails are masked.", variant = Variant.Caption)
    }
  }
  Sheet(passwordSheet, "This PDF has a password", "The email it came with says what it is. It’s kept encrypted on this phone, for the next one.") {
    var password by remember(locked) { mutableStateOf("") }
    val unlock = { val u = locked; if (u != null && password.isNotEmpty()) openFile(u, password) }
    Field(
      "PDF password", password, { password = it; wrongPassword = false }, error = if (wrongPassword) "That password doesn’t open it" else null, keyboard = KeyboardType.Password,
      capitalization = KeyboardCapitalization.None, autoCorrect = false, visual = PasswordVisualTransformation(), imeAction = ImeAction.Done, onSubmit = unlock,
    )
    Button("Open", unlock, fullWidth = true, loading = opening, enabled = password.isNotEmpty() && !opening)
  }

  val openReport = { r: Report ->
    voice = false
    router.push("/ai-report", "chat" to chatId, "id" to r.id)
  }

  BackHandler(voice) { voice = false }

  val canSend = (q.isNotBlank() || files.isNotEmpty()) && !busy && !opening

  // ScrollView's onContentSizeChange → scrollToEnd: follow the content height once it is laid out.
  LaunchedEffect(Unit) { snapshotFlow { scroll.maxValue }.collect { if (turns.isNotEmpty()) scroll.animateScrollTo(it) } }

  Column(Modifier.fillMaxSize().background(theme.canvas)) {
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
      val viewport = maxHeight
      Column(
        Modifier.fillMaxWidth().verticalScroll(scroll).heightIn(min = viewport).padding(horizontal = 16.dp, vertical = 16.dp),
        Arrangement.spacedBy(12.dp),
      ) {
        if (turns.isEmpty()) {
          Welcome(viewport - 32.dp, voice || viewport < 440.dp, { talk() }) { send(it) }
        } else {
          for (t in turns) {
            if (t.role == "user") UserBubble(t.text, t.files) else {
              Answer(t.text, live = t === turns.last())
              t.cards.forEachIndexed { i, card -> Entering(delayMs = 120 + i * 120) { AnswerCardView(card) } }
            }
            t.drafts.forEachIndexed { i, d ->
              Entering(delayMs = 120 + i * 120) { DraftCard(d, { saveEntries(listOf(d)) }, { undoEntry(d) }, if (d.investmentId == null) ({ editEntry(d) }) else null, when (d.type) {
                "create" -> ({ router.push("/investment/${d.id}") })
                "account" -> ({ router.push("/accounts") })
                "budget" -> ({ router.push("/budgets") })
                "goal" -> ({ router.push("/goals") })
                else -> null
              }) }
            }
            // Ones that look like a repeat stay for a tap of their own.
            val fresh = t.drafts.filter { it.open && !it.duplicate }
            if (fresh.size > 1) Button("Save all ${fresh.size}", { saveEntries(fresh) }, fullWidth = true, icon = "check")
            if (t.statement) {
              val from = turns.take(turns.indexOf(t)).lastOrNull { it.attached.isNotEmpty() }?.attached
              Entering(delayMs = 120) {
                Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
                  Button("Read the whole statement", { if (from != null) readStatementFiles(from) }, fullWidth = true, icon = "ms:fact_check", enabled = from != null)
                  Text(if (from != null) "Finds every payment, checks the totals, and can add the account." else "The file isn’t kept with the chat. Attach it again to read it.", variant = Variant.Small)
                }
              }
            }
            t.report?.let { r -> Entering { ReportCard(r) { openReport(r) } } }
            if (t === turns.last() && t.next.isNotEmpty() && !busy) Entering(Modifier.padding(top = 4.dp), delayMs = 300) { IdeaChips(t.next.map { Suggestion(it, "arrowRight") }, 1) { send(it) } }
          }
          if (busy && !voice) Typing(step) // asked by voice: the waves below show it instead
          val err = error
          if ((err != null || turns.last().role == "user") && !busy) {
            Entering(Modifier.padding(start = 36.dp), ms = FAST, down = false) {
              Column(
                Modifier.border(1.dp, theme.danger.copy(alpha = 0.3f), RadiusCard).background(theme.surface, RadiusCard).padding(horizontal = 14.dp, vertical = 10.dp),
                Arrangement.spacedBy(8.dp),
              ) {
                Text(err ?: "Stopped before it answered.", variant = Variant.Small, tone = if (err != null) Tone.Danger else null)
                Text("Try again", Modifier.tap { answer(turns) }, Variant.Label, tone = Tone.Primary)
              }
            }
          }
        }
      }
    }

    // Composer, stuck to the bottom and lifted with the keyboard
    val dock = Modifier.background(theme.canvas).windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars)).padding(horizontal = 16.dp, vertical = 8.dp)
    AnimatedContent(
      voice, transitionSpec = { (slideInVertically(tween(320, easing = EASE_OUT)) { it / 2 } + fadeIn(tween(220))) togetherWith fadeOut(tween(140)) using SizeTransform(clip = false) { _, _ -> tween(320, easing = EASE_OUT) } },
      contentAlignment = Alignment.BottomCenter, label = "dock",
    ) { talking ->
    if (talking) VoiceBar(useAi.getState().lang, busy, step, failed = error != null && !busy, reply, onAsk = { text, aloud -> send(text, aloud, byVoice = true) }, onStop = { job?.cancel() }, onClose = { voice = false })
    else Column {
    if (turns.isNotEmpty()) Divider()
    if (files.isNotEmpty() || opening) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
      for (f in files) FileChip(f.name, f.text == null, theme.fg) { files = files - f }
      if (opening) Text("Opening…", variant = Variant.Small)
    }
    Row(
      Modifier.fillMaxWidth().then(dock),
      Arrangement.spacedBy(8.dp), Alignment.Bottom,
    ) {
      val shape = RoundedCornerShape(24.dp)
      Row(
        Modifier.weight(1f).background(theme.surface, shape).border(1.dp, glowEdge(), shape).padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        Arrangement.spacedBy(8.dp), Alignment.Bottom,
      ) {
        Box(Modifier.pressable(0.9f, label = "Add a photo or file", enabled = !busy && !opening) { attachSheet.present() }.size(36.dp), Alignment.Center) { Icon("ms:attach_file", 22, theme.fgMuted) }
        TextInput(
          q, { q = it }, Modifier.weight(1f).heightIn(min = 36.dp, max = 120.dp).padding(vertical = 8.dp).semantics { contentDescription = "Your question" },
          placeholder = if (files.isNotEmpty()) "Add a note, or just send" else if (turns.isEmpty()) "Type a question" else "Ask a follow-up", multiline = true, imeAction = ImeAction.Send, onSubmit = { send(q) },
        )
        if (busy) RoundButton("ms:stop", "Stop", true) { job?.cancel() } else if (q.isNotBlank() || files.isNotEmpty()) RoundButton("arrowRight", "Send", canSend) { send(q) }
      }
      // The small orb. On an empty chat the big one is the mic, so this one steps aside.
      if (turns.isNotEmpty()) Box(Modifier.pressable(0.92f, "light", label = "Talk") { talk() }.size(48.dp), Alignment.Center) {
        VoiceOrb("ready", { 0f }, Modifier.requiredSize(70.dp))
        Icon("ms:mic", 22, Color.White)
      }
    }
    }
    }
  }
}

/** Past chats on this phone: open one, or delete it. */
@Composable
private fun HistorySheet(ref: SheetRef, current: String, onOpen: (String, List<ChatTurn>) -> Unit) {
  var chats by remember { mutableStateOf<List<Chat>?>(null) }
  LaunchedEffect(ref.visible) { if (ref.visible) chats = ChatStore.list() }
  fun remove(all: Boolean, c: Chat?) = dialog(
    if (all) "Delete all chats?" else "Delete this chat?", "Its reports go too. Your entries stay.",
    listOf(
      DialogButton("Cancel", "cancel"),
      DialogButton("Delete", "destructive") {
        App.scope.launch {
          if (all) ChatStore.clear() else if (c != null) ChatStore.delete(c.id)
          if (all || c?.id == current) onOpen(UUID.randomUUID().toString(), emptyList())
          chats = ChatStore.list()
        }
      },
    ),
  )
  Sheet(ref, "Past chats", "Kept on this phone only", scrollable = true) {
    val list = chats
    if (list != null && list.isEmpty()) Text("Chats and reports you make show up here.", variant = Variant.Muted)
    for (c in list.orEmpty()) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
      val n = c.turns.count { it.report != null }
      ListRow(
        c.title, Modifier.weight(1f), subtitle = dayLabel(c.updatedAt) + if (n > 0) " · $n ${if (n == 1) "report" else "reports"}" else "",
        icon = if (n > 0) "pie" else "sms", onPress = { ref.dismiss(); onOpen(c.id, c.turns) },
      )
      IconButton("close", "Delete chat ${c.title}", { remove(false, c) })
    }
    if (!list.isNullOrEmpty()) Button("Delete all chats", { remove(true, null) }, variant = ButtonVariant.Link, fullWidth = true)
  }
}

/** An empty chat: the orb is the way in. It glows and breathes but listens only once tapped. `small`: the dock or the keyboard needs the room, so it steps aside. */
@Composable
private fun Welcome(height: androidx.compose.ui.unit.Dp, small: Boolean, onTalk: () -> Unit, onPick: (String) -> Unit) {
  val ideas = useLiveQuery(listOf("transactions", "budgets", "goals", "categories")) { suggestions(it) }.data
  val aura = (height * 0.5f).coerceIn(220.dp, 330.dp)
  Column(Modifier.fillMaxWidth().heightIn(min = height), Arrangement.SpaceBetween, Alignment.CenterHorizontally) {
    Entering(Modifier.fillMaxWidth()) {
      Column(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
        Text(greeting(), variant = Variant.Label, tone = Tone.Primary)
        Text("What would you like to know?", variant = Variant.Display, px = 27, line = 34, align = TextAlign.Center)
      }
    }

    AnimatedVisibility(!small, enter = fadeIn(tween(300)) + scaleIn(tween(420, easing = EASE_OUT), 0.8f) + expandVertically(tween(320)), exit = fadeOut(tween(180)) + scaleOut(tween(240), 0.6f) + shrinkVertically(tween(320))) {
      Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(aura), Alignment.Center) {
          VoiceAura(Modifier.matchParentSize())
          Box(Modifier.pressable(0.94f, "medium", label = "Tap to talk", onPress = onTalk).size(aura * 0.62f), Alignment.Center) {
            VoiceOrb("ready", { 0f }, Modifier.matchParentSize())
            Icon("ms:mic", 48, Color.White)
          }
        }
        Text("Tap to talk", variant = Variant.Heading)
        Text("English or Tamil. Or type below.", Modifier.padding(top = 2.dp), Variant.Small)
      }
    }

    Column(Modifier.fillMaxWidth().padding(top = 16.dp), Arrangement.spacedBy(8.dp)) {
      Entering(delayMs = 120) { IdeaChips(ideas.orEmpty(), 2, onPick) }
      Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        Icon("lock", 12, theme.fgSubtle)
        Text(
          if (useAi.getState().transactions) "Your AI gets totals, names, balances, matching entries and files you add. Never bank SMS." else "Your AI gets totals, names, balances and files you add. Not single entries or bank SMS.",
          variant = Variant.Caption, tone = Tone.Subtle, align = TextAlign.Center,
        )
      }
    }
  }
}

@Composable
private fun bubbleMax(share: Float) = ((LocalConfiguration.current.screenWidthDp - 32) * share).dp

@Composable
private fun FileChip(name: String, picture: Boolean, color: Color, onRemove: (() -> Unit)? = null) = Row(
  Modifier.background(color.copy(alpha = 0.1f), RoundedCornerShape(12.dp)).padding(start = 10.dp, end = if (onRemove != null) 2.dp else 10.dp, top = 2.dp, bottom = 2.dp).heightIn(min = 32.dp),
  Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
) {
  Icon(if (picture) "image" else "ms:description", 16, color)
  Text(name, Modifier.widthIn(max = 180.dp), Variant.Small, color = color, maxLines = 1)
  if (onRemove != null) Box(Modifier.pressable(0.9f, label = "Remove $name", onPress = onRemove).size(36.dp), Alignment.Center) { Icon("close", 14, color) }
}

private val PICTURE = Regex("\\.(?:jpe?g|png|webp|heic)$|^Photo$", RegexOption.IGNORE_CASE)

@Composable
private fun UserBubble(text: String, files: List<String>) {
  Row(Modifier.fillMaxWidth(), Arrangement.End) {
    Entering(Modifier.widthIn(max = bubbleMax(0.85f)), ms = FAST) {
      Box(Modifier.background(theme.primary, RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp)).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          for (f in files) FileChip(f, PICTURE.containsMatchIn(f), theme.onPrimary)
          SelectionContainer { Text(text, color = theme.onPrimary) }
        }
      }
    }
  }
}

/** The assistant's words: straight on the page, beside a small orb that is alive on the newest answer. The figures follow as cards. */
@Composable
private fun Answer(text: String, live: Boolean) {
  Entering(Modifier.fillMaxWidth().padding(top = 4.dp)) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      Avatar(live)
      Column(Modifier.weight(1f).padding(top = 4.dp), Arrangement.spacedBy(6.dp)) { RichText(text) }
    }
  }
}

@Composable
private fun Avatar(live: Boolean = true) = Box(Modifier.size(30.dp), Alignment.Center) {
  if (live) VoiceOrb("ready", { 0f }, Modifier.requiredSize(42.dp))
  else Box(Modifier.size(26.dp).background(theme.primarySoft, CircleShape))
  Icon("ms:auto_awesome", 13, if (live) Color.White else theme.primary)
}

private val BOLD = Regex("""(\*\*[^*]+\*\*)""")
private val BULLET = Regex("""^\s*(?:[-*•]|\d+[.)])\s+(.*)""")
private val HEADING = Regex("""^#+\s*""")

/** Just enough markdown for chat answers: paragraphs, "- " bullets and **bold**. */
@Composable
private fun RichText(text: String) {
  fun inline(line: String) = buildAnnotatedString {
    var last = 0
    for (m in BOLD.findAll(line)) {
      append(line.substring(last, m.range.first))
      withStyle(SpanStyle(fontWeight = FontWeight(600))) { append(m.value.substring(2, m.value.length - 2)) }
      last = m.range.last + 1
    }
    append(line.substring(last))
  }
  SelectionContainer {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
      for (line in text.split("\n").filter { it.isNotBlank() }) {
        val bullet = BULLET.find(line)
        if (bullet != null) {
          Row(Modifier.padding(start = 2.dp), Arrangement.spacedBy(8.dp)) {
            Text("•")
            Text(inline(bullet.groupValues[1]), Modifier.weight(1f, fill = false))
          }
        } else {
          Text(inline(line.replaceFirst(HEADING, "")))
        }
      }
    }
  }
}

@Composable
private fun Typing(step: String?) {
  Entering(Modifier.semantics { contentDescription = step ?: "Thinking" }, ms = FAST, down = false) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
      Avatar()
      val shape = RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp)
      Row(
        Modifier.height(40.dp).border(1.dp, theme.line, shape).background(theme.surface, shape).padding(horizontal = 16.dp),
        Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
      ) {
        for (i in 0 until 3) Dot(i * 160)
        if (step != null) Text(step, Modifier.padding(start = 6.dp), Variant.Small, maxLines = 1)
      }
    }
  }
}

@Composable
private fun Dot(delayMs: Int) {
  val v by rememberInfiniteTransition(label = "dot").animateFloat(
    0.3f, 1f, infiniteRepeatable(tween(360, easing = LinearEasing), RepeatMode.Reverse, StartOffset(delayMs)), label = "dot",
  )
  Box(Modifier.size(8.dp).graphicsLayer { alpha = v; translationY = (1 - v) * 2.dp.toPx() }.background(theme.fgMuted, CircleShape))
}

@Composable
private fun RoundButton(icon: String, label: String, enabled: Boolean, onPress: () -> Unit) {
  Box(
    Modifier.pressable(0.9f, enabled = enabled, label = label, onPress = onPress).size(36.dp).background(if (enabled) theme.primary else theme.fill, CircleShape),
    Alignment.Center,
  ) { Icon(icon, 18, if (enabled) theme.onPrimary else theme.fgSubtle, 2.4f) }
}
