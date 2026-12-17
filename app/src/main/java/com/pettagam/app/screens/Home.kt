package com.pettagam.app.screens

import com.pettagam.app.components.SplitBar
import com.pettagam.app.components.DueRow
import com.pettagam.app.components.DueTile
import com.pettagam.app.ui.Field
import com.pettagam.app.ui.GlowOrb
import com.pettagam.app.ui.Headline
import com.pettagam.app.ui.Sheet
import com.pettagam.app.ui.rememberSheetRef
import com.pettagam.app.ui.Reading
import androidx.compose.foundation.layout.widthIn
import com.pettagam.app.components.MonthDial
import com.pettagam.app.theme.FontFigures
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import com.pettagam.app.ui.Panel
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.pettagam.app.App
import com.pettagam.app.budget.budgetOverview
import com.pettagam.app.components.BUDGET_TEXT
import com.pettagam.app.components.ChestMark
import com.pettagam.app.components.Icon
import com.pettagam.app.components.MonthSpendBars
import com.pettagam.app.components.topShares
import com.pettagam.app.components.RankedShares
import com.pettagam.app.components.MonthValue
import com.pettagam.app.components.categoryIcon
import com.pettagam.app.db.listTransactions
import com.pettagam.app.db.useLiveQuery
import com.pettagam.app.lib.Kv
import com.pettagam.app.lib.dateLabel
import com.pettagam.app.lib.dayMonth
import com.pettagam.app.lib.haptic
import com.pettagam.app.lib.money
import com.pettagam.app.lib.papersDue
import com.pettagam.app.lib.paperLine
import com.pettagam.app.db.listVehicles
import com.pettagam.app.lib.monthRange
import com.pettagam.app.lib.nextMonthDay
import com.pettagam.app.lib.tidyName
import com.pettagam.app.lib.toFixed
import com.pettagam.app.nav.router
import com.pettagam.app.onboarding.WelcomeSeen
import com.pettagam.app.reports.categoryBreakdown
import com.pettagam.app.reports.insights
import com.pettagam.app.reports.monthlyTrend
import com.pettagam.app.reports.netWorth
import com.pettagam.app.reports.spendPace
import com.pettagam.app.sms.isSmsReadingAvailable
import com.pettagam.app.sms.pendingSms
import com.pettagam.app.sync.describeSyncError
import com.pettagam.app.sync.syncNow
import com.pettagam.app.sync.useSyncStatus
import com.pettagam.app.theme.Duration
import com.pettagam.app.theme.EASE_OUT
import com.pettagam.app.theme.hex
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Amount
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.Divider
import com.pettagam.app.ui.Empty
import com.pettagam.app.ui.ListRow
import com.pettagam.app.ui.RadiusChip
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.SectionTitle
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.pressable
import com.pettagam.app.ui.tap
import com.pettagam.app.ui.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/** Sync state as a small coloured icon: green synced, teal spinning while syncing, amber offline, red problem. */
@Composable
private fun SyncIcon(label: String, spinning: Boolean, bg: Color, ink: Color, onPress: () -> Unit) {
  val turn = remember { Animatable(0f) }
  LaunchedEffect(spinning) {
    if (spinning) while (true) {
      turn.snapTo(0f)
      turn.animateTo(1f, tween(900, easing = LinearEasing))
    } else turn.snapTo(0f)
  }
  Box(Modifier.pressable(0.9f, label = label, onPress = onPress).clip(CircleShape).background(bg).size(32.dp), Alignment.Center) {
    Icon("sync", 15, ink, 2.4f, Modifier.graphicsLayer { rotationZ = turn.value * 360f })
  }
}

private const val NAME_KEY = "profile.name"

internal fun greeting(hour: Int) = when (hour) { in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; else -> "Good evening" }

/** The top of Home: your initial as a lit orb, the greeting and your name. Tap to set or change the name (kept on this phone). */
@Composable
private fun Greeting(now: Calendar, modifier: Modifier = Modifier) {
  var name by remember { mutableStateOf(Kv.getItem(NAME_KEY).orEmpty()) }
  var draft by remember { mutableStateOf("") }
  val sheet = rememberSheetRef()
  val hello = greeting(now.get(Calendar.HOUR_OF_DAY))
  val date = SimpleDateFormat("EEE, d MMM", Locale.ENGLISH).format(now.time)
  val label = if (name.isEmpty()) "$hello. Add your name" else "$hello, $name. Change your name"
  Row(
    modifier.pressable(0.98f, label = label) { draft = name; sheet.present() }.semantics { heading() },
    Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
  ) {
    GlowOrb(theme.primary, 60) { ink ->
      if (name.isEmpty()) ChestMark(20, ink)
      else Text(String(Character.toChars(name.codePointAt(0))).uppercase(), color = ink, px = 18, line = 22, weight = 700, family = FontFigures)
    }
    Column(Modifier.weight(1f)) {
      Text(if (name.isEmpty()) date else "$hello · $date", variant = Variant.Caption, maxLines = 1)
      Text(name.ifEmpty { hello }, variant = Variant.Display, px = 24, line = 30, letterSpacing = -0.4, maxLines = 1)
      if (name.isEmpty()) Text("Add your name", variant = Variant.Caption, weight = 500, tone = Tone.Primary)
    }
  }
  val save = {
    name = draft.trim()
    Kv.setItem(NAME_KEY, name)
    sheet.dismiss()
  }
  Sheet(sheet, "What should we call you?", "Shown at the top of Home. Kept on this phone.") {
    Field("Your name", draft, { draft = it }, capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done, onSubmit = save, autoFocus = true, maxLength = 30)
    Button("Save", save, Modifier.fillMaxWidth())
  }
}

/** Staggered 220ms fade-up for each section (design system: 180–240ms ease-out). Once per visit, not on every tab switch. */
@Composable
private fun Section(i: Int, content: @Composable ColumnScope.() -> Unit) {
  var shown by rememberSaveable { mutableStateOf(false) }
  val p = remember { Animatable(if (shown) 1f else 0f) }
  val rise = with(LocalDensity.current) { 25.dp.toPx() }
  LaunchedEffect(Unit) {
    if (!shown) p.animateTo(1f, tween(Duration.ENTER, i * Duration.STAGGER, EASE_OUT))
    shown = true
  }
  Column(Modifier.fillMaxWidth().graphicsLayer { alpha = p.value; translationY = (1f - p.value) * rise }, Arrangement.spacedBy(8.dp), content = content)
}

private fun ago(ms: Long?): String {
  if (ms == null || ms == 0L) return "not synced yet"
  val m = ((System.currentTimeMillis() - ms) / 60_000.0).roundToInt()
  if (m < 1) return "just now"
  if (m < 60) return "$m min ago"
  val h = (m / 60.0).roundToInt()
  return if (h < 24) "$h h ago" else dateLabel(ms)
}

private fun sameDay(a: Calendar, b: Calendar) = a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)

private fun shortDay(ms: Long): String {
  val d = Calendar.getInstance().apply { timeInMillis = ms }
  val today = Calendar.getInstance()
  val y = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, -1) }
  if (sameDay(d, today)) return "today"
  if (sameDay(d, y)) return "yesterday"
  return dayMonth(ms, false)
}

/** Next date for a given day of month (e.g. a card's statement day). */
private fun shortDate(t: Long) = dayMonth(t, false)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HomeScreen() {
  val c = theme
  val sync = useSyncStatus()
  val scope = rememberCoroutineScope()
  // "Restore from Google Drive" on the welcome screens: open Backup once the app is up.
  LaunchedEffect(Unit) {
    if (!WelcomeSeen.restore) return@LaunchedEffect
    WelcomeSeen.restore = false
    router.push("/settings/sync")
  }
  var refreshing by remember { mutableStateOf(false) }

  val range = monthRange(0)
  val start = range.start
  val end = range.end
  val nw = useLiveQuery(listOf("accounts", "transactions", "investments", "investment_entries"), keep = "home.worth") { netWorth(it) }.data
  val month = useLiveQuery(listOf("transactions"), keep = "home.month") { monthlyTrend(it, 1)[0] }.data
  val cats = useLiveQuery(listOf("transactions", "categories"), start, keep = "home.cats") { categoryBreakdown(it, start, end) }.data
  val budget = useLiveQuery(listOf("budgets", "transactions", "categories"), start, keep = "home.budget") { budgetOverview(it, start, end) }.data
  val atRisk = (budget?.categories ?: emptyList()).filter { it.status.state != "ok" }.take(2)
  val tips = useLiveQuery(listOf("transactions", "accounts", "investments"), keep = "home.tips") { insights(it) }.data
  val papers = useLiveQuery(listOf("vehicles"), keep = "home.papers") { papersDue(listVehicles(it)) }.data
  val recent = useLiveQuery(listOf("transactions", "accounts", "categories"), keep = "home.recent") { listTransactions(it, limit = 5) }.data
  // Bank SMS since the last import (no AI): checked on open, on return to the app and after imports.
  // Wrapped in a list so "not loaded yet" and "SMS can't be read here" (null) stay apart.
  val pendingQ = useLiveQuery(listOf("transactions"), keep = "home.pending") { listOf(pendingSms(it)) }
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { pendingQ.reload() }
  val pendingLoaded = pendingQ.data != null
  val pending = pendingQ.data?.get(0)
  val pace = useLiveQuery(listOf("transactions"), keep = "home.pace") { spendPace(it) }.data
  val trend = useLiveQuery(listOf("transactions"), keep = "home.trend") { monthlyTrend(it, 6) }.data

  val spent = month?.expense ?: 0.0
  val earned = month?.income ?: 0.0
  val saved = earned - spent
  val now = Calendar.getInstance()
  val daysLeft = now.getActualMaximum(Calendar.DAY_OF_MONTH) - now.get(Calendar.DAY_OF_MONTH)
  val monthName = SimpleDateFormat("MMMM", Locale.ENGLISH).format(Date())
  // Last month's running total on the same day, for "₹X less than Oct by today".
  val prevByToday = pace?.let { it.previous.getOrNull(min(it.today, it.previous.size - 1)) ?: 0.0 } ?: 0.0
  val shares = topShares(cats ?: emptyList())
  val avgSpend = if (!trend.isNullOrEmpty()) trend.sumOf { it.expense } / trend.size else 0.0
  val tip = tips?.find { !it.startsWith("Add a few") }

  val cardDues = (nw?.cards ?: emptyList()).filter { it.due > 0.5 }
  // Next installment after this month's dividend (estimated until the auction is recorded); finished chits drop off.
  val chits = (nw?.chits ?: emptyList()).filter { !it.summary.done && it.summary.next != null }
  val emis = nw?.emis ?: emptyList()
  val hasDues = cardDues.isNotEmpty() || chits.isNotEmpty() || emis.isNotEmpty()
  val empty = recent != null && recent.isEmpty() && nw != null && nw.bankCount == 0 && nw.investments == 0.0

  val onRefresh: () -> Unit = {
    refreshing = true
    scope.launch {
      try {
        syncNow(App.db)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        // Offline isn't a failure: a calm note. Anything else: one plain sentence, never the raw server text.
        val d = describeSyncError(e.message ?: e.toString())
        if (d.offline) toast.info("You’re offline", "Your changes are saved on this phone and will back up when you’re back online.")
        else {
          haptic.error()
          toast.error("Couldn’t back up", d.message)
        }
      } finally {
        refreshing = false
      }
    }
  }

  // Backup state. "off" (only on this phone) is a choice, so it stays neutral, not a warning.
  val syncLabel = when (sync.state) {
    "off" -> "Not backed up · set up Google Drive backup"
    "locked" -> "Backup locked · enter your sync password"
    "syncing" -> "Backing up…"
    "offline" -> "Offline${if (sync.pending > 0) " · ${sync.pending} to back up" else ""}"
    "error" -> "Backup problem · tap to retry"
    else -> "Backed up ${ago(sync.lastSyncAt)}"
  }
  val (syncBg, syncInk) = when (sync.state) {
    "off" -> c.fill to c.fgMuted
    "error" -> c.dangerSoft to c.danger
    "offline", "locked" -> c.warningSoft to c.warningFg
    "syncing" -> c.primarySoft to c.primary
    else -> c.successSoft to c.successFg
  }

  PullToRefreshBox(refreshing, onRefresh, Modifier.fillMaxSize().background(c.canvas)) {
    Screen(tab = true) {
      Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp)) {
        // Greeting + sync state
        Section(0) {
          Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Greeting(now, Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
              SyncIcon(syncLabel, sync.state == "syncing", syncBg, syncInk) {
                if (sync.state == "error") scope.launch { runCatching { syncNow(App.db) } } else router.push("/settings/sync")
              }
            }
          }
        }

        // Net worth: the figure, then what makes it up, have against owe.
        Section(1) {
          val have = nw?.bank ?: 0.0
          val invested = nw?.investments ?: 0.0
          val owe = nw?.let { it.creditCardDue + it.loans + it.chitDues } ?: 0.0
          Column(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp, start = 2.dp, end = 2.dp), Arrangement.spacedBy(16.dp)) {
            Headline("Net worth", money(nw?.net ?: 0.0), "${if (saved >= 0) "+" else "−"}${money(abs(saved))}", saved >= 0, "since ${dateLabel(start).take(6)}")
            SplitBar(listOf(have to c.primary, invested to c.brass, owe to c.danger))
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
              Part("Cash & banks", money(have), c.primary) { router.push("/accounts") }
              Part("Invested", money(invested), c.brass) { router.push("/investments") }
              Part("You owe", money(owe), c.danger) { router.push("/accounts") }
            }
          }
        }

        // This month, day by day, around a dial (pace against last month in full is in Reports).
        Section(1) {
          SectionTitle(monthName, action = "Reports", onAction = { router.push("/reports") })
          Panel(gap = 14.dp) {
            var day by remember { mutableStateOf<Int?>(null) }
            val daily = pace?.current?.let { l -> l.mapIndexed { i, v -> v - (if (i > 0) l[i - 1] else 0.0) } }.orEmpty()
            val overall = budget?.overall
            val today = now.get(Calendar.DAY_OF_MONTH) - 1
            MonthDial(
              daily, now.getActualMaximum(Calendar.DAY_OF_MONTH), today, overall?.status?.used, overall?.status?.state ?: "ok", day, { day = it },
              "${money(spent)} spent in $monthName" + if (overall != null) " of a ${money(overall.status.limit)} budget" else "",
              Modifier.align(Alignment.CenterHorizontally).widthIn(max = 360.dp).fillMaxWidth(),
            ) {
              val d = day
              Column(Modifier.fillMaxWidth(0.44f), Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally) {
                Text(if (d != null) dayMonth(start + d * 86_400_000L + 43_200_000L, false) else "Spent", variant = Variant.Small)
                Text(money(if (d != null) daily.getOrElse(d) { 0.0 } else spent), weight = 600, px = 30, line = 36, letterSpacing = -0.8, family = FontFigures, align = TextAlign.Center, fit = true)
                Text(
                  if (d != null) (if (d == today) "today" else "that day") else if (overall != null) "of ${money(overall.status.limit)}" else if (earned > 0) "of ${money(earned)} earned" else "this month",
                  variant = Variant.Caption, tabular = true,
                )
              }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
              if (overall != null) {
                val over = overall.status.state == "over"
                Reading(if (over) "Over by" else "Left to spend", money(if (over) overall.status.over else overall.status.remaining), Modifier.weight(1f), if (over) c.danger else null)
                Reading("A day", money(overall.status.perDay), Modifier.weight(1f))
              }
              if (pace != null && prevByToday > 0) Reading("Against ${pace.previousLabel}", "${if (spent > prevByToday) "+" else "−"}${money(abs(spent - prevByToday))}", Modifier.weight(1f), if (spent > prevByToday) c.danger else c.success)
              if (overall == null) Reading("Days left", "$daysLeft", Modifier.weight(1f))
            }
            if (atRisk.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              for (r in atRisk) {
                val over = r.status.state == "over"
                Text(
                  "${r.category!!.name.replace(Regex(" & .*"), "")} ${if (over) "${money(r.status.over)} over" else "${(r.status.used * 100).roundToInt()}% used"}",
                  Modifier.tap { router.push("/budgets") }.clip(RadiusChip).background(if (over) c.dangerSoft else c.warningSoft).padding(horizontal = 10.dp, vertical = 4.dp),
                  Variant.Caption, weight = 500, tone = BUDGET_TEXT[r.status.state],
                )
              }
            }
            if (budget != null && budget.overall == null && budget.categories.isEmpty()) {
              Text("Set a monthly budget ›", Modifier.tap { router.push("/budgets") }, Variant.Caption, weight = 500, tone = Tone.Primary)
            }
          }
        }

        // Updates under the net worth: bank SMS waiting to be imported, then what falls due soon.
        if (pending != null && pending.count > 0) {
          Section(1) {
            SmsCard(
              "${pending.count} new bank SMS${if (pending.firstTime) " in 30 days" else ""}",
              listOfNotNull(if (pending.out > 0) "${money(pending.out)} out" else null, if (pending.`in` > 0) "${money(pending.`in`)} in" else null)
                .joinToString(" · ").ifEmpty { "Transfers and card payments" },
              tabular = true,
            )
          }
        } else if (isSmsReadingAvailable && pendingLoaded && pending == null) {
          // SMS can't be read yet (no permission): the plain prompt; Review asks for it.
          Section(1) { SmsCard("Bank SMS", "Turn your bank alerts into entries") }
        }

        // A vehicle's paper about to expire, or expired: the most pressing one.
        papers?.firstOrNull()?.let { d ->
          Section(1) {
            Panel {
              ListRow(
                "${d.vehicle.name} · ${d.paper.label}", icon = d.paper.icon, iconColor = paperColor(d.date),
                subtitle = paperLine(d.paper, d.date) + if (papers.size > 1) " · ${papers.size - 1} more" else "", subtitleColor = paperColor(d.date),
                onPress = { if (papers.size > 1) router.push("/garage") else router.push("/vehicle", "id" to d.vehicle.id) },
              )
            }
          }
        }

        // Dues
        if (hasDues) {
          Section(2) {
            SectionTitle("Upcoming dues", action = "Accounts", onAction = { router.push("/accounts") })
            val tiles = cardDues.map { d ->
              val pay = d.dueDay?.takeIf { it != 0 }?.let { nextMonthDay(it) }
              val billing = d.billingDay?.takeIf { it != 0 }?.let { nextMonthDay(it) }
              DueTile("${d.name}${if (!d.last4.isNullOrEmpty()) " ••${d.last4}" else ""}", money(d.due), if (pay != null) "Pay by ${shortDate(pay)}" else if (billing != null) "Statement ${shortDate(billing)}" else "Outstanding", pay) { router.push("/account-form", "id" to d.id) }
            } + emis.map { l ->
              val on = nextMonthDay(l.dueDay)
              DueTile("${l.name} EMI", l.emi?.takeIf { it != 0.0 }?.let { money(it) } ?: "EMI", "${shortDate(on)} · ${money(l.outstanding)} left", on) { router.push("/account-form", "id" to l.id) }
            } + chits.map { ch ->
              val s = ch.summary
              val next = s.next!!
              DueTile(ch.name, money(next.net), "Month ${next.m} of ${s.schedule.size}${if (next.recorded) "" else " · est."}", s.nextDueDate) { router.push("/investment/${ch.id}") }
            }
            // Soonest first; ones without a date last.
            val line = tiles.sortedBy { it.on ?: Long.MAX_VALUE }
            Panel { line.forEachIndexed { i, t -> DueRow(t, first = i == 0, last = i == line.lastIndex) } }
          }
        }

        if (empty) {
          Section(3) {
            Empty(
              "Start by adding your bank accounts and cards.\nAdd the last 4 digits so bank SMS match automatically.", art = "accounts",
              action = { Button("Add account", { router.push("/account-type") }, size = ButtonSize.Sm, icon = "plus") },
            )
          }
        }

        // Where it went: a ranked list, quieter than the main chart.
        if (shares.isNotEmpty()) {
          Section(4) {
            SectionTitle("Where it went", action = "Categories", onAction = { router.push("/reports") })
            Panel {
              Column(Modifier.fillMaxWidth()) { RankedShares(shares, spent, onPress = { router.push("/reports") }) }
            }
          }
        }

        // The last six months, small.
        if (trend != null && trend.any { it.expense > 0 }) {
          Section(5) {
            SectionTitle("Last 6 months", detail = "${money(avgSpend)} a month on average")
            Panel {
              Column(Modifier.fillMaxWidth()) { MonthSpendBars(trend.map { MonthValue(it.label, it.expense) }) }
            }
          }
        }

        // Insight
        if (tip != null) {
          Section(4) {
            Panel {
              Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon("bulb", 18, c.brassFg, 2f)
                Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                  Text("Insight", variant = Variant.Small, weight = 500, tone = Tone.Brass)
                  Text(tip, tone = Tone.Default)
                }
              }
            }
          }
        }

        // Investments
        if (nw != null && nw.allocation.isNotEmpty()) {
          Section(6) {
            SectionTitle("Investments", action = "Portfolio", onAction = { router.push("/investments") })
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              for (pair in nw.allocation.take(4).chunked(2)) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                  for (a in pair) {
                    val g = if (a.invested > 0) (a.value - a.invested) / a.invested * 100 else 0.0
                    Panel(Modifier.weight(1f), onPress = { router.push("/investments") }) {
                      Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
                        Text("${a.label} · ${a.count}", variant = Variant.Caption, weight = 500, maxLines = 1)
                        Amount(money(a.value), size = 16, weight = 600, letterSpacing = -0.2)
                        Text(
                          if (g != 0.0) "${if (g > 0) "+" else "−"}${toFixed(abs(g), 1)}% overall" else "${money(a.invested)} invested",
                          variant = Variant.Caption, weight = if (g != 0.0) 500 else 400, tone = Tone.Default,
                          color = if (g > 0) c.success else if (g < 0) c.danger else null, maxLines = 1,
                        )
                      }
                    }
                  }
                }
              }
            }
          }
        }

        // Recent
        if (recent != null && recent.isNotEmpty()) {
          Section(7) {
            SectionTitle("Recent", action = "All transactions", onAction = { router.push("/transactions") })
            Panel {
              Column(Modifier.fillMaxWidth()) {
                recent.forEachIndexed { i, r ->
                  val sign = when (r.type) { "income" -> "+"; "expense" -> "−"; else -> "" }
                  val title = if (r.type == "transfer") "${r.accountName} → ${r.toAccountName ?: "?"}"
                  else tidyName(r.merchant ?: r.categoryName ?: (if (r.type == "income") "Income" else "Expense"))
                  if (i > 0) Divider()
                  ListRow(
                    title,
                    icon = categoryIcon(r.categoryName, r.type, r.categoryIcon),
                    iconColor = if (r.type == "transfer") null else r.categoryColor?.let { hex(it) },
                    subtitle = listOf(r.categoryName, if (r.type != "transfer") r.accountName else null, shortDay(r.date)).filter { !it.isNullOrEmpty() }.joinToString(" · "),
                    right = "$sign${money(r.amount)}",
                    rightColor = when (r.type) { "income" -> c.success; "expense" -> c.danger; else -> c.fg },
                    onPress = { router.push("/transaction-form", "id" to r.id) },
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun SmsCard(title: String, caption: String, tabular: Boolean = false) {
  Panel {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
      Icon("sms", 22, theme.primary)
      Column(Modifier.weight(1f)) {
        Text(title, variant = Variant.Label, tone = Tone.Default)
        Text(caption, variant = Variant.Caption, tabular = tabular, maxLines = 1)
      }
      Button("Review", { router.push("/sms-import") }, variant = ButtonVariant.Tinted, size = ButtonSize.Sm)
    }
  }
}

/** One part of net worth, keyed to its colour in the bar above. */
@Composable
private fun RowScope.Part(label: String, value: String, ink: Color, onPress: () -> Unit) {
  Column(Modifier.weight(1f).pressable(0.96f, onPress = onPress), Arrangement.spacedBy(3.dp)) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
      Box(Modifier.size(7.dp).background(ink, RoundedCornerShape(2.dp)))
      Text(label, variant = Variant.Caption, maxLines = 1)
    }
    Text(value, Modifier.fillMaxWidth(), Variant.Heading, weight = 600, family = FontFigures, fit = true)
  }
}
