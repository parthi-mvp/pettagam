package com.pettagam.app.screens

import com.pettagam.app.components.INVESTMENT_TYPE_COLOR
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.lerp
import com.pettagam.app.components.DueRow
import com.pettagam.app.components.DueTile
import com.pettagam.app.lib.treemap
import com.pettagam.app.theme.FontFigures
import com.pettagam.app.ui.Headline
import com.pettagam.app.ui.IconButton
import com.pettagam.app.ui.Panel
import com.pettagam.app.ui.Reading
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.pettagam.app.catalog.matchBank
import com.pettagam.app.components.BankLogo
import com.pettagam.app.components.INVESTMENT_TYPE_OPTIONS
import com.pettagam.app.db.INVESTMENT_TYPE_LABELS
import com.pettagam.app.db.Investment
import com.pettagam.app.db.InvestmentEntry
import com.pettagam.app.db.dbl
import com.pettagam.app.db.hasKnownValue
import com.pettagam.app.db.listInvestments
import com.pettagam.app.db.long
import com.pettagam.app.db.returnOf
import com.pettagam.app.db.str
import com.pettagam.app.db.useLiveQuery
import com.pettagam.app.lib.dateLabel
import com.pettagam.app.lib.haptic
import com.pettagam.app.lib.money
import com.pettagam.app.lib.pct
import com.pettagam.app.lib.usesGrams
import com.pettagam.app.nav.router
import com.pettagam.app.theme.SERIES_COLORS
import com.pettagam.app.theme.hex
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.ui.Divider
import com.pettagam.app.ui.Empty
import com.pettagam.app.ui.Header
import com.pettagam.app.ui.IconTile
import com.pettagam.app.ui.ListRow
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.SectionTitle
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.pressable
import kotlin.math.abs

private val ICON: Map<String, String> = INVESTMENT_TYPE_OPTIONS.associate { it.value to it.icon }
private const val DAY = 86_400_000L
private const val SOON = 90 * DAY

// Chits have no market gain (their result is on the chit screen), so they count at value, not at a fake loss.
private fun investedOf(i: Investment) = if (i.type == "chit") i.currentValue else i.investedAmount

/** JS String(n). */
private fun str(n: Double) = java.math.BigDecimal.valueOf(n).stripTrailingZeros().toPlainString()

private data class TypeGroup(val type: String, val group: List<Investment>, val value: Double, val color: String)

@Composable
fun InvestmentsScreen() {
  val list = useLiveQuery(listOf("investments", "investment_entries"), keep = "invest.list") { d -> listInvestments(d) }.data
  var filter by rememberSaveable { mutableStateOf<String?>(null) }
  val now = remember { System.currentTimeMillis() }
  val items = list ?: emptyList()

  val value = items.sumOf { it.currentValue }
  val invested = items.sumOf { investedOf(it) }
  val gain = value - invested
  // Whole-portfolio XIRR: every entry of every holding (chits aside, they have their own maths, and policies whose value isn't known) and today's value.
  val allEntries = useLiveQuery(listOf("investments", "investment_entries"), keep = "invest.entries") { d ->
    d.all(
      """SELECT e.investment_id, e.kind, e.amount, e.date FROM investment_entries e JOIN investments i ON i.id = e.investment_id
         WHERE e.deleted = 0 AND i.deleted = 0 AND i.type != 'chit'""",
    ).map { InvestmentEntry(investmentId = it.str("investment_id") ?: "", kind = it.str("kind") ?: "buy", date = it.long("date") ?: 0, amount = it.dbl("amount") ?: 0.0) }
  }.data?.groupBy { it.investmentId }
  val counted = items.filter { it.type != "chit" && hasKnownValue(it.type, allEntries?.get(it.id).orEmpty()) }
  val yearly = if (allEntries != null) returnOf(counted.flatMap { allEntries[it.id].orEmpty() }, counted.sumOf { it.currentValue }, now) else null

  // Types by value, biggest first; each keeps one colour for the bar, legend and section.
  val types = items.map { it.type }.distinct()
    .map { type -> val group = items.filter { it.type == type }; Triple(type, group, group.sumOf { it.currentValue }) }
    .sortedByDescending { it.third }
    .mapIndexed { idx, (type, group, v) -> TypeGroup(type, group, v, SERIES_COLORS[idx % SERIES_COLORS.size]) }

  val maturing = items.filter { val m = it.maturityDate; m != null && m != 0L && m >= now && m - now <= SOON }.sortedBy { it.maturityDate }

  val shown = if (filter != null) types.filter { it.type == filter } else types
  fun toggle(type: String) {
    haptic.selection()
    filter = if (filter == type) null else type
  }

  if (list != null && items.isEmpty()) {
    Screen(tab = true) {
      Header("Investments")
      Empty(
        "Track FDs, post office schemes, PPF, EPF, NPS, mutual funds, stocks, gold, chit funds and more.\nEverything you own, in one place.",
        art = "investments",
        action = { Button("Add investment", { router.push("/investment-type") }, size = ButtonSize.Sm, icon = "plus") },
      )
    }
    return
  }

  Screen(tab = true) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.Top) {
      Box(Modifier.weight(1f)) {
        Headline(
          "Investments", money(value), if (invested > 0) "${if (gain >= 0) "+" else "−"}${money(abs(gain))}" else null, gain >= 0,
          if (invested > 0) "${pct(gain / invested * 100)} overall" else null,
        )
      }
      IconButton("plus", "Add investment", { router.push("/investment-type") })
    }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp), Arrangement.spacedBy(12.dp)) {
      Reading("Put in", money(invested), Modifier.weight(1f))
      Reading("A year", if (yearly != null) pct(yearly * 100) else "–", Modifier.weight(1f), yearly?.let { if (it >= 0) theme.success else theme.danger })
      Reading("Holdings", "${items.size}", Modifier.weight(1f))
    }

    // Where the money sits: each block's size is its share. Tap one to see only that kind below.
    if (types.size > 1 && value > 0) PortfolioMap(types, value, filter) { toggle(it) }

    // What needs attention: maturities in the next 90 days.
    if (maturing.isNotEmpty() && filter == null) {
      Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle("Maturing soon")
        Panel {
          maturing.forEachIndexed { idx, i ->
            DueRow(DueTile(i.name, money(i.currentValue), INVESTMENT_TYPE_LABELS[i.type] ?: i.type, i.maturityDate) { router.push("/investment/${i.id}") }, idx == 0, idx == maturing.lastIndex)
          }
        }
      }
    }

    // Holdings by type, biggest first.
    for (g in shown) {
      Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(INVESTMENT_TYPE_LABELS[g.type] ?: g.type, dot = hex(g.color), detail = money(g.value))
        Panel {
          Column(Modifier.fillMaxWidth()) {
            g.group.forEachIndexed { idx, i ->
              val gi = i.currentValue - i.investedAmount
              val prized = i.type == "chit" && i.currentValue == 0.0 && i.investedAmount > 0
              val showGain = i.investedAmount > 0 && i.type != "chit"
              val q = i.quantity
              val r = i.interestRate
              val md = i.maturityDate
              val sub = listOfNotNull(
                i.institution?.ifEmpty { null },
                if (q != null && q != 0.0) "${str(q)} ${if (usesGrams(i.type)) "g" else "units"}" else null,
                if (r != null && r != 0.0) "${str(r)}%" else null,
                if (md != null && md != 0L) "matures ${dateLabel(md)}" else null,
              ).joinToString(" · ")
              if (idx > 0) Divider()
              ListRow(
                i.name, leading = { InvestmentMark(i) }, subtitle = sub.ifEmpty { null }, right = money(i.currentValue),
                rightSub = if (showGain) pct(gi / i.investedAmount * 100) else if (prized) "Prized" else null,
                rightSubColor = if (showGain && gi != 0.0) (if (gi > 0) theme.success else theme.danger) else null,
                onPress = { router.push("/investment/${i.id}") },
              )
            }
          }
        }
      }
    }
  }
}

/** The bank's logo for deposits at a known bank (an SBI FD), else the type's icon. */
@Composable
internal fun InvestmentMark(inv: Investment) {
  val icon = ICON[inv.type] ?: "trend"
  if (matchBank(inv.institution) != null) BankLogo(institution = inv.institution, fallback = icon) else IconTile(icon, color = INVESTMENT_TYPE_COLOR[inv.type]?.let { hex(it) })
}

/** The portfolio as a map of blocks in each kind's colour, softened so the words on them read in any theme. */
@Composable
private fun PortfolioMap(types: List<TypeGroup>, total: Double, filter: String?, onPick: (String) -> Unit) {
  BoxWithConstraints(Modifier.fillMaxWidth().height(236.dp)) {
    val w = maxWidth
    val h = maxHeight
    val blocks = remember(types.map { it.value }, w) { treemap(types.map { it.value }, w / h) }
    types.forEachIndexed { i, g ->
      val b = blocks[i]
      val bw = w * b.w - 4.dp
      val bh = h * b.h - 4.dp
      val ink = hex(g.color)
      val on = filter == g.type
      val label = INVESTMENT_TYPE_LABELS[g.type] ?: g.type
      val share = "${Math.round(g.value / total * 100)}%"
      val tint by animateColorAsState(lerp(theme.surface, ink, if (on) 0.6f else if (filter != null) 0.1f else if (theme.dark) 0.34f else 0.26f), label = "block")
      val shape = RoundedCornerShape(14.dp)
      Box(
        Modifier.offset(w * b.x + 2.dp, h * b.y + 2.dp).pressable(0.97f, label = "$label, $share. ${if (on) "Show everything" else "Show only these"}", selected = on) { onPick(g.type) }
          .size(bw, bh).clip(shape).background(tint).padding(horizontal = 10.dp, vertical = 8.dp),
      ) {
        val roomy = bw > 92.dp && bh > 74.dp
        if (bw > 44.dp && bh > 28.dp) Text(share, weight = 600, px = if (roomy) 22 else 14, line = if (roomy) 26 else 18, family = FontFigures, maxLines = 1)
        if (bw > 64.dp && bh > 52.dp) Column(Modifier.align(Alignment.BottomStart)) {
          Text(label, variant = Variant.Caption, weight = 500, tone = Tone.Default, maxLines = if (roomy) 2 else 1)
          if (roomy) Text(money(g.value), variant = Variant.Caption, maxLines = 1)
        }
      }
    }
  }
}
