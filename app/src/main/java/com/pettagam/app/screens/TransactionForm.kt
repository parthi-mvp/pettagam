package com.pettagam.app.screens

import com.pettagam.app.lib.payoutKind
import com.pettagam.app.lib.kindLabel
import androidx.compose.ui.platform.LocalFocusManager
import kotlin.math.sign
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.draw.drawWithContent
import com.pettagam.app.theme.FontFigures
import com.pettagam.app.ui.FloatingFooter
import com.pettagam.app.ui.EdgeBlur
import com.pettagam.app.ui.DateRow
import com.pettagam.app.ui.RowDivider
import com.pettagam.app.ui.FormRow
import com.pettagam.app.ui.FormPanel
import com.pettagam.app.ui.glow
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GeoSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.content.FileProvider
import com.pettagam.app.App
import com.pettagam.app.ai.AiDraft
import com.pettagam.app.ai.Cat
import com.pettagam.app.ai.aiDraftFromImage
import com.pettagam.app.ai.aiDraftTransaction
import com.pettagam.app.ai.aiReady
import com.pettagam.app.ai.aiSuggestCategoryAndTags
import com.pettagam.app.budget.budgetAlert
import com.pettagam.app.budget.budgetOverview
import com.pettagam.app.components.AccountPicker
import com.pettagam.app.components.AiThinking
import com.pettagam.app.components.CategoryGrid
import com.pettagam.app.components.CategoryTile
import com.pettagam.app.components.Icon
import com.pettagam.app.components.Option
import com.pettagam.app.components.TagContext
import com.pettagam.app.components.TagField
import com.pettagam.app.components.useUsage
import com.pettagam.app.db.INVESTMENT_TYPE_LABELS
import com.pettagam.app.db.Transaction
import com.pettagam.app.db.entryForTxn
import com.pettagam.app.db.getTransaction
import com.pettagam.app.db.linkTransaction
import com.pettagam.app.db.listAccounts
import com.pettagam.app.db.listCategories
import com.pettagam.app.db.listInvestments
import com.pettagam.app.db.listVehicles
import com.pettagam.app.db.vehicleHint
import com.pettagam.app.db.save
import com.pettagam.app.db.softDelete
import com.pettagam.app.db.str
import com.pettagam.app.db.tagTotals
import com.pettagam.app.db.useLiveQuery
import com.pettagam.app.lib.photoBase64
import com.pettagam.app.lib.STARTER_TAGS
import com.pettagam.app.lib.defaultInflowKind
import com.pettagam.app.lib.haptic
import com.pettagam.app.lib.money
import com.pettagam.app.lib.monthRange
import com.pettagam.app.lib.parseDate
import com.pettagam.app.lib.parseTags
import com.pettagam.app.lib.tagsColumn
import com.pettagam.app.lib.toInputDate
import com.pettagam.app.lib.usesUnits
import com.pettagam.app.nav.LightStatusBar
import com.pettagam.app.nav.Params
import com.pettagam.app.nav.StackOptions
import com.pettagam.app.nav.router
import com.pettagam.app.security.pauseAppLock
import com.pettagam.app.security.resumeAppLock
import com.pettagam.app.sms.VIA_LABELS
import com.pettagam.app.theme.hex
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.AmountInput
import com.pettagam.app.ui.BackButton
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.Card
import com.pettagam.app.ui.Chips
import com.pettagam.app.ui.Choice
import com.pettagam.app.ui.DateField
import com.pettagam.app.ui.DialogButton
import com.pettagam.app.ui.Field
import com.pettagam.app.ui.GroupLabel
import com.pettagam.app.ui.HeroBackdrop
import com.pettagam.app.ui.IconTile
import com.pettagam.app.ui.OptionRow
import com.pettagam.app.ui.PressableScale
import com.pettagam.app.ui.Sheet
import com.pettagam.app.ui.StickyFooter
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.TileGrid
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.dialog
import com.pettagam.app.ui.pressable
import com.pettagam.app.ui.rememberSheetRef
import com.pettagam.app.ui.tap
import com.pettagam.app.ui.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.Collator
import kotlin.math.max
import kotlin.math.roundToInt

private val TYPES = listOf(Choice("expense", "Expense"), Choice("income", "Income"), Choice("transfer", "Transfer"))

/**
 * "Paid via" choices for an account: how money can move through it. Cash, wallets and people have none
 * (the account already says it). ATM isn't offered: a withdrawal is a transfer to Cash.
 */
private val VIA_CHOICES: Map<String, List<String>> = mapOf(
  "bank" to listOf("upi", "card", "transfer", "cheque", "autopay"),
  "overdraft" to listOf("upi", "transfer", "cheque"),
  "credit_card" to listOf("card", "upi"),
  "pay_later" to listOf("upi", "card"),
)

/** One switch between Expense / Income / Transfer: header crossfade, pill slide, content fade. */
private const val SWITCH_MS = 260

/**
 * Header gradient per type (top → middle → bottom). Expense keeps the colour theme's; income is green
 * (money in, as everywhere in the app) and transfers a neutral slate, so the type reads at a glance.
 * Dark in both modes, like the theme's header, so the white text stays readable.
 */
private val HERO_TINT: Map<String, List<String>> = mapOf(
  "income" to listOf("#1f7a4d", "#155c3a", "#0b3a24"),
  "transfer" to listOf("#3b4f73", "#29395a", "#172238"),
)

/** Tiles shown before "More": the user's most-used categories. */
private const val GRID = 8

private val PILL_EASE = CubicBezierEasing(0.77f, 0f, 0.175f, 1f)
private val EASE_IN_OUT = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)

/** JS `String(n)`: 450 → "450", 450.5 → "450.5". */
private fun jsNumber(n: Double) = if (n % 1.0 == 0.0 && kotlin.math.abs(n) < 1e15) n.toLong().toString() else n.toString()

/** Fades (and slides, `dir`) its content in once, when it first appears. */
@Composable
private fun FadeIn(dir: Int = 0, content: @Composable ColumnScope.() -> Unit) {
  val a = remember { Animatable(0f) }
  LaunchedEffect(Unit) { a.animateTo(1f, tween(SWITCH_MS + 120, easing = FastOutSlowInEasing)) }
  // `dir`: slides in from that side (1 = from the right), as the type switch moved.
  Column(Modifier.fillMaxWidth().graphicsLayer { alpha = a.value; translationX = (1f - a.value) * dir * 40.dp.toPx() }, content = content)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TransactionFormScreen(p: Params) {
  val c = theme
  val ctx = LocalContext.current
  val density = LocalDensity.current
  val scope = rememberCoroutineScope()
  val id = p["id"]?.ifEmpty { null }
  val describeParam = p["describe"]?.ifEmpty { null }
  val accounts = useLiveQuery(listOf("accounts")) { listAccounts(it) }.data
  val categories = useLiveQuery(listOf("categories")) { listCategories(it) }.data
  val counts = useUsage("category_id")
  // Budget progress per category for this month: a thin line on each category tile.
  val budgets = useLiveQuery(listOf("budgets", "transactions", "categories")) { budgetOverview(it, monthRange(0).start, monthRange(0).end) }.data
  fun budgetOf(cid: String) = budgets?.categories?.find { it.budget.categoryId == cid }?.status
  val chevron = c.fgSubtle

  var type by rememberSaveable { mutableStateOf(p["type"]?.takeIf { t -> TYPES.any { it.value == t } } ?: "expense") }
  val typeIndex = max(0, TYPES.indexOfFirst { it.value == type })
  var amount by rememberSaveable { mutableStateOf(p["amount"] ?: "") }
  var chosenAccountId by rememberSaveable { mutableStateOf(p["accountId"]?.ifEmpty { null }) }
  var toAccountId by rememberSaveable { mutableStateOf(p["toAccountId"]?.ifEmpty { null }) }
  var categoryId by rememberSaveable { mutableStateOf(p["categoryId"]?.ifEmpty { null }) }
  var date by rememberSaveable { mutableStateOf(p["date"]?.takeIf { parseDate(it) != null } ?: toInputDate(System.currentTimeMillis())) }
  var merchant by rememberSaveable { mutableStateOf(p["merchant"] ?: "") }
  var note by rememberSaveable { mutableStateOf(p["note"] ?: "") }
  var vehicleId by rememberSaveable { mutableStateOf(p["vehicleId"]?.ifEmpty { null }) }
  var tags by rememberSaveable { mutableStateOf(listOf<String>()) }
  // Scrolled until the amount header is gone under the status bar: the strip takes the page colour.
  val scroll = rememberScrollState()
  var heroHeight by remember { mutableIntStateOf(0) }
  var tabWidth by remember { mutableIntStateOf(0) }
  // How it was paid. Until the user picks, it follows the method they use most on this account.
  var via by rememberSaveable { mutableStateOf<String?>(null) }
  var viaTouched by rememberSaveable { mutableStateOf(false) }
  var aiTags by remember { mutableStateOf(listOf<String>()) }
  val usedTags = useLiveQuery(listOf("transactions")) { tagTotals(it) }.data
  var existing by remember { mutableStateOf<Transaction?>(null) }
  // The form was filled from the saved entry once; after that the user's edits (kept across recreation) win.
  var filledFromExisting by rememberSaveable { mutableStateOf(false) }
  var suggesting by remember { mutableStateOf(false) }
  var describe by rememberSaveable { mutableStateOf("") }
  var filling by remember { mutableStateOf(false) }
  // One save per tap: a double tap must not insert the entry twice.
  var saving by remember { mutableStateOf(false) }
  val catSheet = rememberSheetRef()
  val scanSheet = rememberSheetRef()
  val invSheet = rememberSheetRef()
  val investments = useLiveQuery(listOf("investments")) { listInvestments(it) }.data
  val vehicles = useLiveQuery(listOf("vehicles")) { listVehicles(it) }.data ?: emptyList()
  val hintId = useLiveQuery(listOf("transactions", "vehicles"), merchant) { vehicleHint(it, merchant) }.data
  val ai = aiReady()

  StackOptions(headerShown = false)

  LaunchedEffect(id) {
    if (id == null) return@LaunchedEffect
    // Money into or out of an investment is edited there (it keeps the two in step).
    entryForTxn(App.db, id)?.let { router.replace("/investment/${it.investmentId}") }
    val t = getTransaction(App.db, id) ?: return@LaunchedEffect
    existing = t
    if (filledFromExisting) return@LaunchedEffect
    filledFromExisting = true
    type = t.type
    amount = jsNumber(t.amount)
    chosenAccountId = t.accountId
    toAccountId = t.toAccountId
    categoryId = t.categoryId
    date = toInputDate(t.date)
    merchant = t.merchant ?: ""
    note = t.note ?: ""
    tags = parseTags(t.tags)
    vehicleId = t.vehicleId
    via = t.via
    viaTouched = true
  }

  // Default to the first account until the user picks one.
  val accountId = chosenAccountId ?: accounts?.firstOrNull()?.id
  val account = accounts?.find { it.id == accountId }
  val viaChoices = account?.let { VIA_CHOICES[it.type] } ?: emptyList()
  val usualVia = useLiveQuery(listOf("transactions"), accountId) { d ->
    accountId?.let {
      d.first("SELECT via FROM transactions WHERE deleted = 0 AND account_id = ? AND via IS NOT NULL GROUP BY via ORDER BY COUNT(*) DESC LIMIT 1", listOf(it))?.str("via")
    }
  }.data
  val shownVia = if (viaTouched) via else usualVia
  // An imported method the chips don't offer (ATM, RTGS) is kept as it is, not dropped on save.
  val keptVia = existing?.via?.takeIf { it.isNotEmpty() && it !in viaChoices && shownVia == it }
  val effectiveVia = shownVia?.takeIf { it in viaChoices } ?: keptVia
  val amt = amount.replace(",", "").trim().let { if (it.isEmpty()) 0.0 else it.toDoubleOrNull() ?: 0.0 }.takeIf { !it.isNaN() } ?: 0.0
  val noun = when (type) { "income" -> "income"; "transfer" -> "transfer"; else -> "expense" }

  fun onSave() {
    // Editing: wait for the saved entry, or Save would add a copy instead of updating it.
    if (saving || (id != null && existing == null)) return
    val whenMs = parseDate(date)
    if (amt <= 0) return dialog("Enter an amount")
    if (accountId == null) return dialog("Add an account first", "Go to More → Accounts → Add.")
    if (type == "transfer" && (toAccountId == null || toAccountId == accountId)) return dialog("Pick a different destination account")
    if (whenMs == null) return dialog("Date must be DD/MM/YYYY")
    val ex = existing
    val t = type
    val cat = categoryId
    saving = true
    App.scope.launch {
      // Keep the time of day for existing entries; new ones use now if the date is today.
      val now = System.currentTimeMillis()
      val sameDay = ex != null && toInputDate(ex.date) == date
      val ts = if (sameDay) ex!!.date else if (toInputDate(now) == date) now else whenMs + 12 * 3600_000L
      save(
        App.db,
        Transaction(
          id = ex?.id ?: "", type = t, amount = amt, accountId = accountId,
          toAccountId = if (t == "transfer") toAccountId else null, categoryId = if (t == "transfer") null else cat,
          date = ts, merchant = merchant.trim().ifEmpty { null }, note = note.trim().ifEmpty { null }, tags = tagsColumn(tags),
          via = effectiveVia, source = ex?.source ?: "manual", smsHash = ex?.smsHash, vehicleId = if (t == "expense") vehicleId else null,
        ),
      )
      haptic.success()
      val saved = if (ex != null) "Changes saved" else "${noun.replaceFirstChar { it.uppercase() }} of ${money(amt)} saved"
      val alert = if (t == "expense") runCatching { budgetAlert(App.db, ts, cat, ex, amt) }.getOrNull() else null
      if (alert?.kind == "over") toast.warning(saved, alert.text)
      else if (alert != null) toast.info(saved, alert.text)
      else toast.success(saved)
      router.back()
    }.invokeOnCompletion { if (it != null) saving = false } // saved: the page is closing, a second tap mustn't save again
  }

  fun onDelete() {
    val ex = existing ?: return
    haptic.warning()
    dialog(
      "Delete transaction?", null,
      listOf(
        DialogButton("Cancel", "cancel"),
        DialogButton("Delete", "destructive") {
          App.scope.launch {
            softDelete(App.db, "transactions", ex.id)
            toast.info("Transaction deleted")
            router.back()
          }
        },
      ),
    )
  }

  fun fill(getDraft: suspend (List<String>, List<Cat>) -> AiDraft) {
    filling = true
    scope.launch {
      try {
        val d = getDraft((accounts ?: emptyList()).map { it.name }, (categories ?: emptyList()).map { Cat(it.name, it.kind) })
        fun accId(name: String?) = accounts?.find { it.name == name }?.id
        val kind = if (d.type == "income") "income" else "expense"
        type = d.type
        if (d.amount != null && d.amount != 0.0) amount = jsNumber(d.amount)
        accId(d.account)?.let { chosenAccountId = it }
        accId(d.toAccount)?.let { toAccountId = it }
        categoryId = categories?.find { it.kind == kind && it.name == d.category }?.id
        if (!d.merchant.isNullOrEmpty()) merchant = d.merchant
        if (!d.note.isNullOrEmpty()) note = d.note
        if (!d.date.isNullOrEmpty()) date = d.date
        haptic.success()
        toast.info(if (d.amount != null && d.amount != 0.0) "Filled in. Check it and save." else "Couldn’t find an amount. Fill it in below.")
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        haptic.error()
        toast.error(e.message ?: e.toString())
      } finally {
        filling = false
      }
    }
  }

  fun fillFromText() {
    val text = describe.trim()
    if (text.isNotEmpty()) fill { accs, cats -> aiDraftTransaction(text, accs, cats) }
  }

  fun readBill(uri: Uri) {
    scope.launch {
      val b64 = withContext(Dispatchers.IO) { runCatching { photoBase64(ctx, uri) }.getOrNull() }
      if (b64 != null) fill { accs, cats -> aiDraftFromImage(b64, accs, cats) }
    }
  }

  // The camera and gallery send the app to the background; don't ask for a fingerprint on return.
  // Always resumed, even when nothing was picked.
  val photoUri = remember {
    val f = File(ctx.cacheDir, "bill.jpg")
    FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
  }
  val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
    resumeAppLock()
    if (ok) readBill(photoUri)
  }
  val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
    resumeAppLock()
    if (uri != null) readBill(uri)
  }
  fun scanBill(camera: Boolean) {
    pauseAppLock()
    try {
      if (camera) takePhoto.launch(photoUri) else pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    } catch (e: Exception) {
      resumeAppLock()
      if (camera) dialog("Camera access needed", "Allow camera access in system settings to scan bills.") else toast.error(e.message ?: e.toString())
    }
  }
  // The picker opens after the sheet has finished closing, so the two animations don't collide.
  val pendingScan = remember { arrayOfNulls<Boolean>(1) }
  fun startScan(camera: Boolean) {
    pendingScan[0] = camera
    scanSheet.dismiss()
  }
  fun onScanSheetDismiss() {
    val camera = pendingScan[0]
    pendingScan[0] = null
    if (camera != null) scanBill(camera)
  }

  fun suggestCategory() {
    val kind = if (type == "income") "income" else "expense"
    val mine = (categories ?: emptyList()).filter { it.kind == kind }
    suggesting = true
    scope.launch {
      try {
        val tagNames = ((usedTags ?: emptyList()).map { it.tag } + STARTER_TAGS).distinct()
        val r = aiSuggestCategoryAndTags("$merchant $note".trim(), kind, mine.map { it.name }, tagNames)
        val cid = mine.find { it.name == r.category }?.id
        if (cid != null) categoryId = cid
        // Tags are offered in the Suggested row (one tap), never added on their own.
        aiTags = r.tags
        if (cid != null || r.tags.isNotEmpty()) {
          haptic.selection()
          toast.info(listOfNotNull(if (cid != null) "Category: ${r.category}" else null, if (r.tags.isNotEmpty()) "Suggested tags: ${r.tags.joinToString(", ")}" else null).joinToString(" · "))
        } else toast.info("No clear match. Pick one yourself.")
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        haptic.error()
        toast.error(e.message ?: e.toString())
      } finally {
        suggesting = false
      }
    }
  }

  // Most-used first; the selected one always shows even when it's past the first row.
  val collator = remember { Collator.getInstance() }
  val catKind = if (type == "income") "income" else "expense"
  val kindCats = (categories ?: emptyList())
    .filter { it.kind == catKind }
    .sortedWith(compareByDescending<com.pettagam.app.db.Category> { counts[it.id] ?: 0 }.thenComparator { a, b -> collator.compare(a.name, b.name) })
    .map { Option(it.id, it.name, it.color, it.icon) }
  // Room for a "More" tile when there are more categories than fit.
  val shownCount = if (kindCats.size > GRID) GRID - 1 else GRID
  var gridCats = kindCats.take(shownCount)
  val picked = kindCats.find { it.value == categoryId }
  if (picked != null && picked !in gridCats) gridCats = gridCats.take(shownCount - 1) + picked
  fun pickCategory(cid: String, fromSheet: Boolean = false) {
    haptic.selection()
    categoryId = if (!fromSheet && cid == categoryId) null else cid
    if (fromSheet) catSheet.dismiss()
  }

  // The pill starts moving from the tap itself; a type set from outside a tap (editing, AI fill) jumps there.
  val pill = remember { Animatable(typeIndex.toFloat()) }
  val pillTarget = remember { intArrayOf(typeIndex) }
  LaunchedEffect(typeIndex) {
    if (pillTarget[0] != typeIndex) {
      pillTarget[0] = typeIndex
      pill.snapTo(typeIndex.toFloat())
    }
  }
  fun pickType(t: String) {
    if (t == type) return
    haptic.selection()
    val i = TYPES.indexOfFirst { it.value == t }
    pillTarget[0] = i
    scope.launch { pill.animateTo(i.toFloat(), tween(SWITCH_MS, easing = PILL_EASE)) }
    type = t
    categoryId = null
  }

  val topInset = WindowInsets.statusBars.getTop(density)
  val gap = with(density) { 8.dp.toPx() }
  // Collapsed once the header's amount has gone under the slim bar that takes its place.
  val barPx = with(density) { 64.dp.toPx() }
  // 0 → 1 as the header scrolls under the slim bar: everything about the collapse follows the finger, not a threshold.
  fun collapse() = if (heroHeight <= 0) 0f else (scroll.value / (heroHeight - topInset - barPx - gap).coerceAtLeast(1f)).coerceIn(0f, 1f)
  val scrolled by remember(topInset) { derivedStateOf { collapse() > 0.75f } }
  val barOn by remember(topInset) { derivedStateOf { collapse() > 0.45f } }
  // Which way the type moved (Expense → Income is right): the categories slide in from that side.
  val lastType = remember { intArrayOf(typeIndex) }
  val dir = remember(typeIndex) { (typeIndex - lastType[0]).sign.also { lastType[0] = typeIndex } }
  val page = rememberGraphicsLayer()
  val keyboard = WindowInsets.isImeVisible
  // Closing the keyboard leaves the field too: a tag typed but not confirmed is added then, before Save can be tapped.
  // Only on closing, or it would take the focus from the amount as the form opens.
  val focus = LocalFocusManager.current
  val wasOpen = remember { booleanArrayOf(false) }
  LaunchedEffect(keyboard) {
    if (wasOpen[0] && !keyboard) focus.clearFocus()
    wasOpen[0] = keyboard
  }
  // Light icons on the dark header; dark ones once the light page colour is behind the status bar.
  if (!(scrolled && !c.dark)) LightStatusBar()

  Box(Modifier.fillMaxSize().background(c.canvas)) {
    Column(Modifier.fillMaxSize().drawWithContent { page.record { this@drawWithContent.drawContent() }; drawLayer(page) }.background(c.canvas)) {
      Column(Modifier.weight(1f).fillMaxWidth().imePadding().verticalScroll(scroll)) {
        // No bottom padding: the panel's -24dp offset below leaves its 24dp (RN: -mt-6 + paddingBottom 24).
        // Hero: what kind, and how much.
        Box(Modifier.fillMaxWidth().clipToBounds().onSizeChanged { heroHeight = it.height }) {
          // All three backdrops stay drawn. The picked one comes to the top and fades in; the others drop out
          // only after it has covered them (delay), so a switch never shows a gap or a flat flash.
          // One backdrop whose colours blend into the new type's: no layers crossfading, so no flash.
          val tints = HERO_TINT[type]?.map { hex(it) } ?: listOf(c.heroTile, c.heroTop, c.hero)
          val blend = tween<Color>(SWITCH_MS * 2, easing = EASE_IN_OUT)
          val t0 by animateColorAsState(tints[0], blend, label = "hero0")
          val t1 by animateColorAsState(tints[1], blend, label = "hero1")
          val t2 by animateColorAsState(tints[2], blend, label = "hero2")
          // Slides away slower than the page: depth.
          HeroBackdrop(Modifier.matchParentSize().graphicsLayer { translationY = scroll.value * 0.45f }, listOf(t0, t1, t2))
          Column(
            Modifier.zIndex(2f).fillMaxWidth().graphicsLayer {
              // Shrinks, drifts and fades as it goes, handing over to the slim bar.
              val p = collapse()
              translationY = scroll.value * 0.35f
              alpha = (1f - p * 1.4f).coerceIn(0f, 1f)
              val s = 1f - 0.12f * p
              scaleX = s; scaleY = s
              transformOrigin = TransformOrigin(0.5f, 1f)
            }.statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 48.dp),
          ) {
            Row(Modifier.fillMaxWidth().height(40.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
              BackButton(tone = "hero")
              Text(if (existing != null) "Edit $noun" else "Add $noun", variant = Variant.Heading, tone = Tone.OnHero)
              Spacer(Modifier.width(40.dp))
            }

            // Type switch: a white pill slides to the picked tab. Inside it, the dark labels move the other way by
            // the same amount, so the pill reveals the dark label as it passes: no label ever flips colour early.
            Box(
              Modifier.padding(top = 16.dp).fillMaxWidth().height(36.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.1f)).padding(4.dp)
                .onSizeChanged { tabWidth = it.width / TYPES.size },
            ) {
              Row(Modifier.fillMaxSize()) {
                for (o in TYPES) Box(Modifier.weight(1f).fillMaxHeight().pressable(1f, role = Role.Tab, selected = o.value == type) { pickType(o.value) }, Alignment.Center) {
                  Text(o.label, variant = Variant.Label, color = c.onHeroSoft)
                }
              }
              if (tabWidth > 0) {
                val w = with(density) { tabWidth.toDp() }
                Box(Modifier.offset { IntOffset((pill.value * tabWidth).roundToInt(), 0) }.width(w).fillMaxHeight().clip(CircleShape).background(Color.White)) {
                  Row(Modifier.wrapContentWidth(Alignment.Start, unbounded = true).width(w * TYPES.size).fillMaxHeight().offset { IntOffset((-pill.value * tabWidth).roundToInt(), 0) }) {
                    for (o in TYPES) Box(Modifier.width(w).fillMaxHeight(), Alignment.Center) { Text(o.label, variant = Variant.Label, color = c.hero) }
                  }
                }
              }
            }

            Text(
              when (type) { "income" -> "Amount received"; "transfer" -> "Amount moved"; else -> "Enter amount" },
              Modifier.fillMaxWidth().padding(top = 24.dp), Variant.Small, color = c.onHeroSoft, align = TextAlign.Center,
            )
            AmountInput(amount, { amount = it }, Modifier.align(Alignment.CenterHorizontally), hero = true, autoFocus = id == null && describeParam == null)
            if (account != null) {
              Text(
                "${if (type == "income") "into ${account.name}" else "from ${account.name}"}${if (!account.last4.isNullOrEmpty()) " ••${account.last4}" else ""}",
                Modifier.fillMaxWidth(), Variant.Small, color = c.onHeroSoft, align = TextAlign.Center, maxLines = 1,
              )
            }
          }
        }

        // Sheet: rounded panel that overlaps the hero.
        Column(
          Modifier.offset(y = (-24).dp).fillMaxWidth().background(c.canvas, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).navigationBarsPadding()
            // Room under the last field for the floating Save button.
            .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 120.dp),
          Arrangement.spacedBy(20.dp),
        ) {
          if (ai && describeParam != null && id == null) {
            Card {
              Field(
                "Describe it (AI fills the form)", describe, { describe = it }, placeholder = "Paid 450 to Swiggy yesterday from HDFC",
                autoFocus = true, imeAction = ImeAction.Go, onSubmit = { fillFromText() },
              )
              Button("Fill with AI", { fillFromText() }, variant = ButtonVariant.Tinted, size = ButtonSize.Sm, icon = "bulb", loading = filling, enabled = describe.isNotBlank(), fullWidth = true)
            }
          }

          // AI first: a bill fills everything below.
          if (ai && id == null) {
            Row(
              Modifier.fillMaxWidth().pressable(0.98f, enabled = !filling, label = "Scan a bill with AI") { scanSheet.present() }.glow(c.primary).padding(horizontal = 14.dp, vertical = 12.dp),
              Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
              IconTile("ms:document_scanner", color = c.primary, size = 40)
              Column(Modifier.weight(1f)) {
                Text(if (filling) "Reading the bill…" else "Scan a bill", weight = 600)
                Text("Snap or pick a photo; AI fills the form", variant = Variant.Small, maxLines = 1)
              }
              if (filling) AiThinking() else Icon("ms:auto_awesome", 18, c.primary)
            }
          }

          if (type != "transfer") {
            key(type) {
              FadeIn(dir) {
                Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                  Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    GroupLabel("Category")
                    if (ai && (merchant.isNotBlank() || note.isNotBlank())) {
                      if (suggesting) AiThinking()
                      else Row(Modifier.tap { suggestCategory() }, Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                        Icon("bulb", 14, c.primary)
                        Text("Suggest category & tags", variant = Variant.Small, weight = 500, tone = Tone.Primary)
                      }
                    }
                  }
                  TileGrid(0.23f) {
                    for (o in gridCats) key(o.value) { CategoryTile(o, o.value == categoryId, budgetOf(o.value)) { pickCategory(o.value) } }
                    if (kindCats.size > GRID) {
                      PressableScale(
                        { catSheet.present() },
                        Modifier.clip(RoundedCornerShape(12.dp)).background(c.surface).padding(horizontal = 4.dp, vertical = 8.dp),
                        outer = Modifier.fillMaxWidth(0.23f), scaleTo = 0.95f, contentAlignment = Alignment.TopCenter, label = "Search all categories, ${kindCats.size - gridCats.size} more",
                      ) {
                        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
                          IconTile("search", size = 30)
                          Text("More", variant = Variant.Caption, tone = Tone.Default, maxLines = 1)
                        }
                      }
                    }
                  }
                }
              }
            }
          }

          // When, where from and who: one panel of rows, each a tap to change.
          Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            val accs = accounts ?: emptyList()
            if (accs.isEmpty()) Text("No accounts yet. Add one from More → Accounts.", variant = Variant.Muted)
            FormPanel("Details") {
              if (accs.isNotEmpty()) {
                if (type == "transfer") {
                  AccountPicker("From", accs, accountId, { chosenAccountId = it }, row = true)
                  RowDivider()
                  AccountPicker("To", accs, toAccountId, { toAccountId = it }, row = true)
                } else AccountPicker(if (type == "income") "Into" else "Paid from", accs, accountId, { chosenAccountId = it }, row = true)
                RowDivider()
              }
              DateRow("Date", date, { date = it })
              val now = System.currentTimeMillis()
              val today = toInputDate(now)
              val yesterday = toInputDate(now - 86_400_000L)
              Chips(
                listOf(Choice(today, "Today"), Choice(yesterday, "Yesterday")), date.takeIf { it == today || it == yesterday },
                { haptic.selection(); date = it }, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
              )
              if (type != "transfer") {
                RowDivider()
                FormRow(
                  if (type == "income") "From" else "Paid to", merchant, { merchant = it },
                  placeholder = if (type == "income") "Salary, refund…" else "Swiggy, Indian Oil…",
                )
              }
            }
            if (viaChoices.isNotEmpty()) {
              Chips(
                viaChoices.map { Choice(it, VIA_LABELS[it] ?: it) }, effectiveVia,
                {
                  viaTouched = true
                  via = if (it == effectiveVia) null else it // tap the picked one again to clear it
                },
                label = when (type) { "income" -> "Received via"; "transfer" -> "Moved via"; else -> "Paid via" },
              )
            }
            if (type == "expense" && vehicles.isNotEmpty()) Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
              Chips(vehicles.map { Choice(it.id, it.name) }, vehicleId, { vehicleId = if (it == vehicleId) null else it }, label = "Vehicle")
              val hint = vehicles.find { it.id == hintId }
              if (vehicleId == null && hint != null) Text("${merchant.trim()} was for ${hint.name} last time. Tap to use it.", Modifier.tap { vehicleId = hint.id }, Variant.Small, tone = Tone.Primary)
            }
            Field("Note", note, { note = it }, multiline = true, placeholder = "Lunch with team")
            TagField(
              value = tags,
              onChange = { tags = it },
              aiHints = aiTags,
              aiSuggest = if (ai) { names ->
                val kind = if (type == "income") "income" else "expense"
                val mine = (categories ?: emptyList()).filter { it.kind == kind }
                val r = aiSuggestCategoryAndTags("$merchant $note".trim(), kind, mine.map { it.name }, names)
                // Fill the category only when none is picked; a chosen one stays.
                val cid = mine.find { it.name == r.category }?.id
                if (cid != null && categoryId == null && type != "transfer") categoryId = cid
                r.tags
              } else null,
              context = TagContext(
                categoryId = if (type == "transfer") null else categoryId,
                merchant = merchant,
                date = parseDate(date) ?: existing?.date ?: 0L,
                text = listOf(merchant, note, picked?.label).filter { !it.isNullOrEmpty() }.joinToString(" "),
                excludeId = existing?.id,
              ),
            )
          }

          Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            val ex = existing
            if (ex != null && ex.type != "transfer" && investments?.any { it.type != "chit" } == true) {
              OptionRow(
                "This is an investment", { invSheet.present() },
                subtitle = if (ex.type == "expense") "A SIP, FD, stocks… Moves it out of spending" else "Interest, a dividend, or money back from one",
                trailing = { Icon("chevronRight", 18, chevron) },
              ) { IconTile("trend", size = 36) }
            }
            if (ex != null) {
              Box(Modifier.fillMaxWidth().tap { onDelete() }.padding(vertical = 10.dp), Alignment.Center) {
                Text("Delete transaction", variant = Variant.Label, tone = Tone.Danger)
              }
            }
          }
        }
      }
    }
    // The header, collapsed: a slim blurred bar with what it is and how much, once the big one has scrolled away.
    if (barOn) Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().graphicsLayer { alpha = ((collapse() - 0.45f) / 0.55f).coerceIn(0f, 1f) }) {
      EdgeBlur(page, top = true, Modifier.matchParentSize())
      Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 18.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
      ) {
        BackButton()
        // The amount rises into the bar from below, a little large, as if the header's had shrunk into it.
        Column(Modifier.weight(1f).graphicsLayer {
          val k = ((collapse() - 0.45f) / 0.55f).coerceIn(0f, 1f)
          translationY = (1f - k) * 18.dp.toPx()
          val s = 1.15f - 0.15f * k
          scaleX = s; scaleY = s
          transformOrigin = TransformOrigin(0f, 0.5f)
        }) {
          Text(if (existing != null) "Edit $noun" else "Add $noun", variant = Variant.Small, maxLines = 1)
          Text(money(amt), weight = 600, px = 22, line = 28, letterSpacing = -0.5, family = FontFigures, maxLines = 1)
        }
      }
    }
    // Save floats over the page like the other forms; it steps aside while typing, leaving the room to the keyboard.
    if (!keyboard) FloatingFooter(page, Modifier.align(Alignment.BottomCenter)) {
      Button("${if (existing != null) "Save changes" else "Save $noun"}${if (amt != 0.0) " · ${money(amt)}" else ""}", { onSave() }, size = com.pettagam.app.ui.ButtonSize.Lg, fullWidth = true)
    }
  }

  Sheet(catSheet, title = if (type == "income") "Income category" else "Expense category", scrollable = true) {
    CategoryGrid(options = kindCats, value = categoryId, onPick = { pickCategory(it, true) }, createKind = catKind, budgetOf = { budgetOf(it) })
    Box(
      Modifier.align(Alignment.CenterHorizontally).tap {
        catSheet.dismiss()
        router.push("/categories")
      }.padding(horizontal = 12.dp, vertical = 8.dp),
    ) { Text("Manage categories", variant = Variant.Small, weight = 500, tone = Tone.Primary) }
  }

  Sheet(invSheet, title = "Which investment?", subtitle = "It becomes an entry there, and stays in this account as a transfer, not spending.", scrollable = true) {
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
      for (i in (investments ?: emptyList()).filter { it.type != "chit" }) {
        OptionRow(
          i.name,
          {
            invSheet.dismiss()
            val ex = existing
            fun move(kind: String) = App.scope.launch {
              linkTransaction(App.db, ex!!.id, i, kind, null)
              haptic.success()
              toast.success("Moved to ${i.name}", if (usesUnits(i.type) && kind != payoutKind(i.type)) "Add the units on the entry." else null)
              router.replace("/investment/${i.id}")
            }
            // Money in is either what it earned or your own money back: only the person knows, and it changes what's still invested.
            if (ex?.type == "income") dialog(
              "What is this ${money(ex.amount)}?", "What it earned doesn’t change what you’ve put in. Money back from a sale or at the end does.",
              listOf(
                DialogButton("Cancel", "cancel"), DialogButton(kindLabel(i.type, "payout").replace("Maturity / payout", "Sale or maturity")) { move("payout") },
                DialogButton(kindLabel(i.type, payoutKind(i.type))) { move(payoutKind(i.type)) },
              ),
            ) else if (ex != null) move(defaultInflowKind(i.type))
          },
          subtitle = "${INVESTMENT_TYPE_LABELS[i.type]} · ${money(i.currentValue)}",
        ) { IconTile("trend", size = 36) }
      }
    }
  }

  Sheet(scanSheet, title = "Scan a bill", subtitle = "AI reads the amount, merchant and date, and fills the form.", onDismiss = { onScanSheetDismiss() }) {
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
      OptionRow("Take a photo", { startScan(true) }, subtitle = "Use the camera on a bill or receipt", trailing = { Icon("chevronRight", 18, chevron) }) { IconTile("camera", size = 40) }
      OptionRow("Choose from gallery", { startScan(false) }, subtitle = "A photo or screenshot you already have", trailing = { Icon("chevronRight", 18, chevron) }) { IconTile("image", size = 40) }
    }
  }
}
