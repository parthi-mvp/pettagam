package com.pettagam.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pettagam.app.App
import com.pettagam.app.components.Icon
import com.pettagam.app.components.RankedShareItem
import com.pettagam.app.components.RankedShares
import com.pettagam.app.components.TxnList
import com.pettagam.app.components.VehicleArt
import com.pettagam.app.components.categoryIcon
import com.pettagam.app.db.Account
import com.pettagam.app.db.TxnRow
import com.pettagam.app.db.Vehicle
import com.pettagam.app.db.accountBalances
import com.pettagam.app.db.getAccount
import com.pettagam.app.db.getCategory
import com.pettagam.app.db.getVehicle
import com.pettagam.app.db.listAccounts
import com.pettagam.app.db.listTransactions
import com.pettagam.app.db.listVehicles
import com.pettagam.app.db.save
import com.pettagam.app.db.seedCategoryId
import com.pettagam.app.db.softDelete
import com.pettagam.app.db.useLiveQuery
import com.pettagam.app.lib.POLICIES
import com.pettagam.app.lib.Paper
import com.pettagam.app.lib.insurerOf
import com.pettagam.app.lib.SOON_DAYS
import com.pettagam.app.lib.calendarOf
import com.pettagam.app.lib.costSplit
import com.pettagam.app.lib.daysTo
import com.pettagam.app.lib.localTime
import com.pettagam.app.lib.money
import com.pettagam.app.lib.monthRange
import com.pettagam.app.lib.nextPaperDate
import com.pettagam.app.lib.paperLine
import com.pettagam.app.lib.paperWord
import com.pettagam.app.lib.papersDue
import com.pettagam.app.lib.parseDate
import com.pettagam.app.lib.plate
import com.pettagam.app.lib.toInputDate
import com.pettagam.app.lib.until
import com.pettagam.app.lib.with
import com.pettagam.app.nav.Params
import com.pettagam.app.nav.StackOptions
import com.pettagam.app.nav.router
import com.pettagam.app.reminders.useReminderPrefs
import com.pettagam.app.theme.FontDisplay
import com.pettagam.app.theme.hex
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.Chips
import com.pettagam.app.ui.Choice
import com.pettagam.app.ui.DateField
import com.pettagam.app.ui.DateRow
import com.pettagam.app.ui.DialogButton
import com.pettagam.app.ui.Divider
import com.pettagam.app.ui.Field
import com.pettagam.app.ui.FormPanel
import com.pettagam.app.ui.FormRow
import com.pettagam.app.ui.FormSection
import com.pettagam.app.ui.GroupLabel
import com.pettagam.app.ui.IconTile
import com.pettagam.app.ui.ListRow
import com.pettagam.app.ui.OptionRow
import com.pettagam.app.ui.Panel
import com.pettagam.app.ui.Reading
import com.pettagam.app.ui.RowDivider
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.SectionTitle
import com.pettagam.app.ui.Sheet
import com.pettagam.app.ui.Size
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.dialog
import com.pettagam.app.ui.pressable
import com.pettagam.app.ui.rememberSheetRef
import com.pettagam.app.ui.shadowCard
import com.pettagam.app.ui.tap
import com.pettagam.app.ui.toast
import java.util.Calendar
import kotlinx.coroutines.launch

private val KINDS = listOf(Choice("car", "Hatchback"), Choice("suv", "SUV"), Choice("sedan", "Sedan"), Choice("bike", "Bike"), Choice("scooter", "Scooter"))
private val PAINTS = listOf("#E9EBED", "#A9AFB6", "#5C636B", "#1F2226", "#C4242B", "#7A1F2B", "#E0761C", "#E3B21C", "#2F7D4F", "#2456A6", "#6B3FA0", "#7A5A40")
private val PAINT_NAMES = listOf("White", "Silver", "Grey", "Black", "Red", "Maroon", "Orange", "Yellow", "Green", "Blue", "Purple", "Brown")
private const val CHALLAN_SITE = "https://echallan.parivahan.gov.in/index/accused-challan"

private fun paintOf(v: Vehicle) = hex(v.color ?: PAINTS[0])

/** Green while a paper is good, amber in its last month, red once it's past. */
@Composable
internal fun paperColor(date: Long): Color = daysTo(date).let { if (it < 0) theme.danger else if (it <= SOON_DAYS) theme.warning else theme.success }

/** Out to the screen's edges, past the page's side padding. */
private fun Modifier.bleed(side: Dp = 16.dp) = layout { m, c ->
  val px = side.roundToPx()
  val w = c.maxWidth + 2 * px
  val p = m.measure(c.copy(minWidth = w, maxWidth = w))
  layout(c.maxWidth, p.height) { p.place(-px, 0) }
}

/** The number as it is on the vehicle: black on white with the blue IND strip, in both modes. */
@Composable
private fun NumberPlate(number: String) {
  val shape = RoundedCornerShape(5.dp)
  val ink = Color(0xFF14201E)
  Row(Modifier.clip(shape).background(Color.White).border(1.5.dp, ink, shape).height(34.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.fillMaxHeight().background(Color(0xFF1548C8)).padding(horizontal = 6.dp), Arrangement.Center, Alignment.CenterHorizontally) {
      Box(Modifier.size(8.dp).border(1.dp, Color.White.copy(alpha = 0.8f), CircleShape))
      Text("IND", weight = 700, px = 9, line = 12, color = Color.White)
    }
    Text(number, Modifier.padding(horizontal = 10.dp), weight = 700, px = 17, line = 22, letterSpacing = 0.5, color = ink, maxLines = 1)
  }
}

/** A quick tile: what it is, and where it stands. */
@Composable
private fun RowScope.Tile(title: String, state: String, icon: String, color: Color? = null, onPress: () -> Unit) {
  val shape = RoundedCornerShape(12.dp)
  Column(
    Modifier.weight(1f).pressable(0.96f, label = "$title, $state", onPress = onPress).shadowCard(shape).clip(shape).background(theme.surface).padding(horizontal = 6.dp, vertical = 16.dp),
    Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally,
  ) {
    Icon(icon, 30, theme.fgMuted)
    Text(title, weight = 600, size = Size.Lg, maxLines = 1)
    Text(state, variant = Variant.Caption, weight = 600, color = color, maxLines = 1)
  }
}

@Composable
fun GarageScreen(p: Params) {
  val vehicles = useLiveQuery(listOf("vehicles")) { listVehicles(it) }.data
  if (vehicles.isNullOrEmpty()) Screen {
    StackOptions(title = "Garage")
    if (vehicles == null) return@Screen
    Column(Modifier.fillMaxWidth().padding(top = 48.dp), Arrangement.spacedBy(20.dp), Alignment.CenterHorizontally) {
      VehicleArt("suv", hex(PAINTS[0]), Modifier.fillMaxWidth(0.85f))
      Text("Add your car, bike or scooter. Pettagam reminds you about insurance, PUC and service, and shows what each one costs.", Modifier.padding(horizontal = 16.dp), Variant.Muted, align = TextAlign.Center)
      Button("Add a vehicle", { router.push("/vehicle-form") }, icon = "plus")
    }
  } else Garage(vehicles, vehicles.indexOfFirst { it.id == p["id"] }.coerceAtLeast(0))
}

private class AboutVehicle(val fastag: Account?, val balance: Double, val rows: List<TxnRow>)

/** Entries listed on the page; the costs count every one. */
private const val SHOWN = 50

/** One vehicle at a time, large; the strip under it (or a swipe) moves to the next. Below: its papers, costs and entries. */
@Composable
private fun Garage(vehicles: List<Vehicle>, start: Int) {
  val scope = rememberCoroutineScope()
  val uri = LocalUriHandler.current
  val pager = rememberPagerState(start) { vehicles.size }
  // One was just added: show it.
  var known by rememberSaveable { mutableStateOf(vehicles.map { it.id }) }
  LaunchedEffect(vehicles) {
    val added = vehicles.indexOfFirst { it.id !in known }
    known = vehicles.map { it.id }
    if (added >= 0) pager.scrollToPage(added)
  }
  val v = vehicles[pager.currentPage.coerceIn(vehicles.indices)]
  val id = v.id
  val about = useLiveQuery(listOf("vehicles", "transactions", "accounts", "categories"), id, v.fastagId) { db ->
    val tag = v.fastagId?.let { getAccount(db, it) }
    AboutVehicle(tag, tag?.let { accountBalances(db)[it.id] } ?: 0.0, listTransactions(db, vehicleId = id, limit = 100_000).filter { it.type == "expense" })
  }.data
  val fastags = useLiveQuery(listOf("accounts")) { d -> listAccounts(d).filter { it.type == "fastag" } }.data ?: emptyList()
  val sheet = rememberSheetRef()
  val tagSheet = rememberSheetRef()
  var renewing by rememberSaveable { mutableStateOf(Paper.Insurance) }
  var date by rememberSaveable { mutableStateOf("") }
  var insurer by rememberSaveable { mutableStateOf("") }
  fun renew(paper: Paper) {
    renewing = paper
    date = toInputDate(v.until(paper)?.let { nextPaperDate(paper, it) })
    insurer = v.insurerOf(paper) ?: ""
    sheet.present()
  }

  // Read when tapped: the header is drawn before the page, so it can still hold the vehicle shown before this one.
  val shown by rememberUpdatedState(id)
  StackOptions(title = "Garage", headerRight = { Button("Edit", { router.push("/vehicle-form", "id" to shown) }, size = ButtonSize.Sm, variant = ButtonVariant.Tinted, icon = "settings") })

  Screen {
    HorizontalPager(pager, Modifier.bleed(), key = { vehicles[it].id }) { i ->
      val it = vehicles[i]
      Column(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(it.name, Modifier.padding(horizontal = 24.dp), px = 30, line = 38, weight = 600, letterSpacing = -0.4, family = FontDisplay, align = TextAlign.Center, maxLines = 1)
        Box(Modifier.padding(top = 8.dp).height(34.dp)) { it.number?.let { n -> NumberPlate(n) } }
        VehicleArt(it.kind, paintOf(it), Modifier.padding(top = 24.dp, bottom = 8.dp).fillMaxWidth(0.88f))
      }
    }

    Column(Modifier.bleed()) {
      Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        vehicles.forEachIndexed { i, o ->
          val on = i == pager.currentPage
          val worst = papersDue(listOf(o)).firstOrNull()
          Column(
            Modifier.width(72.dp).pressable(0.94f, role = Role.Tab, selected = on, label = o.name + if (worst != null) ", ${worst.paper.label} ${paperLine(worst.paper, worst.date)}" else "") { scope.launch { pager.animateScrollToPage(i) } },
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Box(Modifier.height(48.dp), Alignment.Center) {
              VehicleArt(o.kind, paintOf(o), Modifier.width(64.dp).alpha(if (on) 1f else 0.6f))
              if (worst != null) Box(Modifier.align(Alignment.TopStart).padding(top = 4.dp).size(9.dp).background(paperColor(worst.date), CircleShape))
            }
            Box(Modifier.fillMaxWidth().height(2.dp).background(if (on) theme.fg else Color.Transparent))
          }
        }
        Box(
          Modifier.padding(start = 8.dp).pressable(0.92f, label = "Add a vehicle") { router.push("/vehicle-form") }.size(40.dp).border(1.dp, theme.lineStrong, CircleShape), Alignment.Center,
        ) { Icon("plus", 18, theme.fg) }
      }
      Divider()
      Row(
        Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(theme.canvas, theme.line, theme.canvas))).padding(horizontal = 16.dp, vertical = 22.dp),
        Arrangement.spacedBy(10.dp),
      ) {
        Tile("Challans", "Check now", "ms:gavel") { runCatching { uri.openUri(CHALLAN_SITE) }.onFailure { toast.error("No browser to open it with") } }
        val tag = about?.fastag
        Tile("FASTag", if (tag != null) money(about.balance) else "Link FASTag", "ms:toll") { if (tag != null) router.push("/account", "id" to tag.id) else tagSheet.present() }
        Tile("PUC", paperWord(v.pucUntil), "ms:eco", v.pucUntil?.let { paperColor(it) }) { renew(Paper.Puc) }
      }
    }

    GroupLabel("Insurance")
    val both = POLICIES.all { v.until(it) != null }
    for (policy in POLICIES) {
      val until = v.until(policy)
      if (policy == Paper.ThirdParty && until == null) continue
      Panel {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
          IconTile(policy.icon, color = until?.let { paperColor(it) } ?: theme.fgMuted, size = 44)
          Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(v.insurerOf(policy) ?: if (until != null) policy.label else "No policy added", weight = 600, size = Size.Lg, maxLines = 1)
            if (policy == Paper.ThirdParty || both) Text(if (policy == Paper.ThirdParty) "Third-party" else "Own damage", variant = Variant.Small, maxLines = 1)
            Text(until?.let { paperLine(policy, it) } ?: "Add it to be reminded", variant = Variant.Small, weight = 500, color = until?.let { paperColor(it) }, maxLines = 1)
          }
          Button(if (until != null) "Renew" else "Add", { renew(policy) }, size = ButtonSize.Sm, label = "${if (until != null) "Renew" else "Add"} ${policy.label.lowercase()}")
        }
      }
    }
    if (v.insuranceUntil != null && !both) Text(
      "Third-party policy separate? Add it", Modifier.tap { renew(Paper.ThirdParty) }.padding(horizontal = 4.dp, vertical = 8.dp), Variant.Small, weight = 500, tone = Tone.Primary,
    )

    GroupLabel("Glovebox", Modifier.padding(top = 10.dp))
    Panel {
      listOf(Paper.Service, Paper.Rc, Paper.Tax).forEachIndexed { i, paper ->
        if (i > 0) Divider()
        val until = v.until(paper)
        ListRow(
          paper.label, icon = paper.icon, iconColor = until?.let { paperColor(it) } ?: theme.fgMuted,
          subtitle = if (until != null) paperLine(paper, until) else "Add the date", subtitleColor = until?.let { paperColor(it) }, onPress = { renew(paper) },
        )
      }
      v.notes?.let {
        Divider()
        Text(it, Modifier.padding(top = 12.dp), Variant.Small)
      }
    }
    if (!useReminderPrefs.enabled) Panel {
      ListRow("Turn on reminders", icon = "ms:notifications", subtitle = "A month before, a week before and on the day", onPress = { router.push("/settings/reminders") })
    }

    val rows = about?.rows ?: return@Screen
    val month = monthRange(0)
    val year = calendarOf(System.currentTimeMillis()).get(Calendar.YEAR)
    val thisYear = rows.filter { it.date >= localTime(year, 0, 1) && it.date < localTime(year + 1, 0, 1) }
    val split = costSplit(thisYear)
    GroupLabel("What it costs", Modifier.padding(top = 10.dp))
    Panel(gap = 16.dp) {
      Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
        Reading("This month", money(rows.filter { it.date >= month.start && it.date < month.end }.sumOf { it.amount }), Modifier.weight(1f))
        Reading("In $year", money(thisYear.sumOf { it.amount }), Modifier.weight(1f))
        Reading("In all", money(rows.sumOf { it.amount }), Modifier.weight(1f))
      }
      if (split.isNotEmpty()) RankedShares(split.map { RankedShareItem(it.name, it.name, it.color, categoryIcon(it.name, null, it.icon), it.total) }, split.sumOf { it.total })
    }
    Button("Add an expense", { router.push("/transaction-form", "type" to "expense", "vehicleId" to id) }, variant = ButtonVariant.Secondary, icon = "plus", fullWidth = true)

    SectionTitle("Entries", detail = if (rows.size > SHOWN) "Latest $SHOWN of ${rows.size}" else if (rows.isEmpty()) null else "${rows.size}")
    if (rows.isEmpty()) Text("Nothing yet. Pick ${v.name} under Vehicle when you add or edit an expense.", Modifier.fillMaxWidth().padding(vertical = 12.dp), Variant.Small, align = TextAlign.Center)
    else TxnList(rows.take(SHOWN))
  }

  val paper = renewing
  val old = v.until(paper)
  fun set(to: Long?, pay: Boolean = false) {
    sheet.dismiss()
    val company = insurer.trim().ifEmpty { null }
    App.scope.launch {
      // Read again: another field may have changed since this page loaded.
      val now = getVehicle(App.db, id) ?: return@launch
      save(App.db, now.with(paper, to).let {
        when (paper) {
          Paper.Insurance -> if (to != null) it.copy(insurer = company) else it
          Paper.ThirdParty -> it.copy(thirdPartyInsurer = company.takeIf { to != null })
          else -> it
        }
      })
      if (!pay) return@launch toast.success(if (to == null) "Date removed" else "${paper.label} date saved")
      val cat = getCategory(App.db, seedCategoryId(paper.category))
      router.push("/transaction-form", "type" to "expense", "vehicleId" to id, "categoryId" to cat?.id, "merchant" to company.takeIf { paper in POLICIES }, "note" to "${v.name} ${paper.label}")
    }
  }
  fun submit(pay: Boolean) {
    val to = parseDate(date) ?: return dialog("Pick a date")
    set(to, pay)
  }
  Sheet(sheet, title = paper.label, subtitle = old?.let { paperLine(paper, it) } ?: "Pettagam reminds you before it’s due") {
    if (paper in POLICIES) Field("Company (optional)", insurer, { insurer = it }, placeholder = "IFFCO Tokio", capitalization = KeyboardCapitalization.Words)
    DateField(
      if (paper == Paper.Service) "Next service on" else if (old != null) "Renewed till" else "Valid till", date, { date = it },
      hint = if (old != null) "Check this against the date on the new one." else null,
    )
    Button("Save date", { submit(false) }, fullWidth = true)
    Button("Save and add the payment", { submit(true) }, variant = ButtonVariant.Secondary, fullWidth = true)
    if (old != null) Box(Modifier.fillMaxWidth().tap { set(null) }.padding(vertical = 8.dp), Alignment.Center) { Text("Remove this date", variant = Variant.Label, tone = Tone.Danger) }
  }
  Sheet(tagSheet, title = "Link a FASTag", subtitle = "Shows its balance here") {
    for (f in fastags) OptionRow(f.name, {
      tagSheet.dismiss()
      App.scope.launch { getVehicle(App.db, id)?.let { save(App.db, it.copy(fastagId = f.id)) } }
    }) { IconTile("ms:toll", size = 36) }
    OptionRow("Add a FASTag account", {
      tagSheet.dismiss()
      router.push("/account-form", "type" to "fastag")
    }, subtitle = "Then come back and link it") { IconTile("plus", size = 36) }
  }
}

@Composable
fun VehicleFormScreen(p: Params) {
  val id = p["id"]
  val fastags = useLiveQuery(listOf("accounts")) { d -> listAccounts(d).filter { it.type == "fastag" } }.data ?: emptyList()
  var name by rememberSaveable { mutableStateOf("") }
  var color by rememberSaveable { mutableStateOf(PAINTS[0]) }
  var insurer by rememberSaveable { mutableStateOf("") }
  var thirdParty by rememberSaveable { mutableStateOf("") }
  var kind by rememberSaveable { mutableStateOf("car") }
  var number by rememberSaveable { mutableStateOf("") }
  var dates by rememberSaveable { mutableStateOf(Paper.entries.map { "" }) }
  var fastagId by rememberSaveable { mutableStateOf<String?>(null) }
  var notes by rememberSaveable { mutableStateOf("") }
  var loaded by rememberSaveable { mutableStateOf(id == null) }
  var saving by remember { mutableStateOf(false) }

  LaunchedEffect(id) {
    if (id == null || loaded) return@LaunchedEffect
    App.dbReady.await()
    val v = getVehicle(App.db, id) ?: return@LaunchedEffect
    name = v.name
    kind = v.kind
    color = v.color ?: PAINTS[0]
    insurer = v.insurer ?: ""
    thirdParty = v.thirdPartyInsurer ?: ""
    number = v.number ?: ""
    dates = Paper.entries.map { toInputDate(v.until(it)) }
    fastagId = v.fastagId
    notes = v.notes ?: ""
    loaded = true
  }

  fun onSave() {
    if (saving || !loaded) return
    if (name.isBlank()) return dialog("Name the vehicle", "e.g. “Swift” or “Activa”")
    saving = true
    App.scope.launch {
      val base = Vehicle(id = id ?: "", name = name.trim(), kind = kind, number = plate(number).ifEmpty { null }, fastagId = fastagId, notes = notes.trim().ifEmpty { null }, color = color, insurer = insurer.trim().ifEmpty { null }, thirdPartyInsurer = thirdParty.trim().ifEmpty { null })
      save(App.db, Paper.entries.foldIndexed(base) { i, v, paper -> v.with(paper, parseDate(dates[i])) })
      router.back()
    }.invokeOnCompletion { if (it != null) saving = false } // saved: the page is closing, a second tap mustn't save again
  }

  fun onDelete() = dialog(
    "Remove ${name.trim().ifEmpty { "this vehicle" }}?", "Its dates and reminders go. Its expenses stay in your entries.",
    listOf(
      DialogButton("Cancel", "cancel"),
      DialogButton("Remove", "destructive") {
        App.scope.launch {
          softDelete(App.db, "vehicles", id!!)
          router.back()
        }
      },
    ),
  )

  Screen(footer = { Button(if (id != null) "Save changes" else "Add vehicle", { onSave() }, size = ButtonSize.Lg, fullWidth = true) }) {
    StackOptions(title = if (id != null) "Edit vehicle" else "New vehicle")
    VehicleArt(kind, hex(color), Modifier.align(Alignment.CenterHorizontally).fillMaxWidth(0.7f))
    FormSection {
      Chips(KINDS, kind, { kind = it })
      Row(Modifier.bleed().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(6.dp)) {
        for ((i, c) in PAINTS.withIndex()) Box(
          Modifier.pressable(0.9f, selected = c == color, label = PAINT_NAMES[i]) { color = c }.size(40.dp).border(2.dp, if (c == color) theme.primary else Color.Transparent, CircleShape).padding(5.dp)
            .background(hex(c), CircleShape).border(1.dp, theme.lineStrong, CircleShape),
        )
      }
      Field("Name", name, { name = it }, placeholder = "Tata Punch")
      Field("Number (optional)", number, { number = it }, placeholder = "TN 09 AB 1234", capitalization = KeyboardCapitalization.Characters, autoCorrect = false)
    }
    @Composable
    fun date(paper: Paper, label: String) = DateRow(label, dates[paper.ordinal], { d -> dates = dates.toMutableList().also { it[paper.ordinal] = d } })
    FormPanel("Insurance") {
      FormRow("Company", insurer, { insurer = it }, last = true)
      RowDivider()
      date(Paper.Insurance, "Valid till")
    }
    FormPanel("Third-party insurance", note = "Only if it’s a separate policy.") {
      FormRow("Company", thirdParty, { thirdParty = it }, last = true)
      RowDivider()
      date(Paper.ThirdParty, "Valid till")
    }
    FormPanel("Papers", note = "Fill in what you know; the rest can wait. You get a reminder a month before, a week before and on the day.") {
      (Paper.entries - POLICIES).forEachIndexed { i, paper ->
        if (i > 0) RowDivider()
        date(paper, if (paper == Paper.Service) "Next service" else "${paper.label} till")
      }
    }
    if (fastags.isNotEmpty()) FormSection("FASTag") {
      Chips(fastags.map { Choice(it.id, it.name) }, fastagId, { fastagId = if (it == fastagId) null else it })
    }
    FormSection("Notes") {
      Field("Anything to remember", notes, { notes = it }, multiline = true, placeholder = "Policy number, tyre size…")
    }
    if (id != null) Box(Modifier.fillMaxWidth().tap { onDelete() }.padding(vertical = 10.dp), Alignment.Center) {
      Text("Remove vehicle", variant = Variant.Label, tone = Tone.Danger)
    }
  }
}
