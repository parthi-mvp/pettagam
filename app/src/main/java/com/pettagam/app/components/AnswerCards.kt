package com.pettagam.app.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as Area
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pettagam.app.ai.AnswerCard
import com.pettagam.app.ai.mapObjects
import com.pettagam.app.ai.text
import com.pettagam.app.lib.dayMonth
import com.pettagam.app.lib.enIN
import com.pettagam.app.lib.money
import com.pettagam.app.lib.parseDate
import com.pettagam.app.lib.pct
import com.pettagam.app.nav.router
import com.pettagam.app.theme.EASE_OUT
import com.pettagam.app.theme.FontFigures
import com.pettagam.app.theme.SERIES_COLORS
import com.pettagam.app.theme.hex
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Reading
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.glass
import com.pettagam.app.ui.pressable
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.max

/*
 * What the assistant looked up, drawn under its words. Every figure comes from the lookup itself (ai/Tools.kt),
 * never from the AI's text, so a card can't disagree with the rest of the app.
 */

private fun JSONObject.n(k: String): Double = optDouble(k, 0.0).takeIf { it.isFinite() } ?: 0.0
private val JSONObject.rows get() = optJSONArray("rows").mapObjects { it }
private val JSONObject.name get() = text("name") ?: ""
private fun JSONObject.tint(i: Int): Color = hex(text("_color") ?: SERIES_COLORS[i % SERIES_COLORS.size])

@Composable
fun AnswerCardView(card: AnswerCard) {
  val d = card.data
  val open = when (card.kind) {
    "accounts_and_net_worth" -> "/accounts"
    "budgets" -> "/budgets"
    "investments" -> "/investments"
    "goals" -> "/goals"
    "bills_and_subscriptions" -> "/settings/reminders"
    else -> "/reports"
  }
  Column(Modifier.fillMaxWidth().pressable(0.985f, label = "${card.title}. Open") { router.push(open) }.glass(24.dp, 0.5f).padding(16.dp), Arrangement.spacedBy(14.dp)) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
      Text(card.title, Modifier.weight(1f), Variant.Eyebrow, maxLines = 1)
      (d.text("period") ?: d.text("month"))?.let { Text(it, variant = Variant.Caption, maxLines = 1) }
      Icon("chevronRight", 14, theme.fgSubtle)
    }
    when (card.kind) {
      "query_money" -> Money(d)
      "compare_periods" -> Compare(d)
      "money_in_out" -> InOut(d)
      "list_transactions" -> Entries(d)
      "accounts_and_net_worth" -> Wealth(d)
      "budgets" -> Budgets(d)
      "bills_and_subscriptions" -> Bills(d)
      "investments" -> Holdings(d)
      "goals" -> Goals(d)
    }
  }
}

/** 0 → 1 once, as the card arrives: bars grow and figures count up with it. */
@Composable
private fun arrive(): Animatable<Float, *> {
  val p = remember { Animatable(0f) }
  LaunchedEffect(Unit) { p.animateTo(1f, tween(750, 120, EASE_OUT)) }
  return p
}

@Composable
private fun Big(value: Double, color: Color? = null) {
  val p = arrive()
  Text(money(value * p.value), Modifier.fillMaxWidth(), weight = 600, px = 38, line = 44, letterSpacing = -1.2, family = FontFigures, fit = true, color = color)
}

@Composable
private fun Chip(text: String, good: Boolean?) = Text(
  text, Modifier.background(when (good) { true -> theme.successSoft; false -> theme.dangerSoft; null -> theme.fill }, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp),
  Variant.Small, weight = 600, color = when (good) { true -> theme.successFg; false -> theme.dangerFg; null -> theme.fgMuted }, maxLines = 1,
)

@Composable
private fun Readings(vararg r: Triple<String, String, Color?>) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
  for ((label, value, color) in r) Reading(label, value, Modifier.weight(1f), color)
}

/** Name, figure, and a glowing bar for its size against the largest. */
@Composable
private fun Bars(rows: List<JSONObject>, show: Int = 5, right: (JSONObject) -> String = { money(it.n("total")) }, left: Int = 0) {
  val p = arrive()
  val top = rows.maxOfOrNull { abs(it.n("total")) } ?: 0.0
  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
    rows.take(show).forEachIndexed { i, r ->
      val tint = r.tint(i)
      Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
          r.text("_icon")?.let { Icon(it, 16, tint) }
          Text(r.name, Modifier.weight(1f), weight = 500, maxLines = 1)
          Text(right(r), weight = 600, tabular = true, maxLines = 1)
        }
        Box(Modifier.fillMaxWidth().height(5.dp).background(theme.fill, CircleShape)) {
          val w = if (top > 0) (abs(r.n("total")) / top).toFloat().coerceIn(0.02f, 1f) else 0f
          Box(Modifier.fillMaxWidth((w * p.value).coerceIn(0f, 1f)).fillMaxHeight().background(Brush.horizontalGradient(listOf(tint.copy(alpha = 0.45f), tint)), CircleShape))
        }
      }
    }
    val more = rows.size - show + left
    if (more > 0) Text("and $more more", variant = Variant.Caption)
  }
}

@Composable
private fun Money(d: JSONObject) {
  val rows = d.rows
  val group = d.text("_group") ?: "none"
  Big(d.n("total"), if (d.text("_type") == "income") theme.success else null)
  val count = d.optInt("payments")
  Readings(Triple(if (count == 1) "Entry" else "Entries", enIN(count.toDouble(), 0, 0), null), Triple("A day", money(d.n("average_per_day")), null), Triple("Each", if (count > 0) money(d.n("total") / count) else "–", null))
  when {
    rows.isEmpty() -> Unit
    group == "month" && rows.size in 2..12 -> MonthSpendBars(rows.map { MonthValue(it.name, it.n("total")) })
    group == "month" || group == "day" -> Columns(rows)
    else -> Bars(rows, left = d.optInt("rows_left_out"))
  }
}

/** Slim columns for many days or months; the tallest is lit. */
@Composable
private fun Columns(rows: List<JSONObject>) {
  val p = arrive()
  val v = rows.map { it.n("total") }
  val top = v.maxOrNull() ?: return
  val (lit, base) = theme.brass to theme.primary
  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
    Canvas(Modifier.fillMaxWidth().height(84.dp)) {
      val gap = 2.dp.toPx()
      val w = ((size.width - gap * (v.size - 1)) / v.size).coerceAtMost(18.dp.toPx())
      val step = if (v.size > 1) (size.width - w) / (v.size - 1) else 0f
      v.forEachIndexed { i, x ->
        val h = max((if (top > 0) x / top else 0.0).toFloat() * size.height * p.value, 2.dp.toPx())
        drawRoundRect(if (x == top) lit else base.copy(alpha = 0.65f), Offset(i * step, size.height - h), Area(w, h), CornerRadius(w / 2))
      }
    }
    fun label(s: String) = parseDate(s)?.let { dayMonth(it, false) } ?: s
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
      Text(label(rows.first().name), variant = Variant.Caption)
      Text("Highest: ${label(rows[v.indexOf(top)].name)}, ${money(top)}", variant = Variant.Caption, tone = Tone.Brass)
      Text(label(rows.last().name), variant = Variant.Caption)
    }
  }
}

@Composable
private fun Compare(d: JSONObject) {
  val change = d.n("change")
  val income = d.text("_type") == "income"
  fun good(x: Double): Boolean? = if (x == 0.0) null else (x > 0) == income
  fun signed(x: Double) = "${if (x > 0) "+" else if (x < 0) "−" else ""}${money(abs(x))}"
  Big(d.n("total"))
  Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
    Chip(signed(change) + if (d.has("change_percent")) " · ${pct(d.n("change_percent"))}" else "", good(change))
    Text("from ${money(d.n("before"))}", variant = Variant.Small, maxLines = 1)
  }
  val p = arrive()
  val top = max(d.n("total"), d.n("before"))
  if (top > 0) Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
    for ((label, v, on) in listOf(Triple(d.text("period") ?: "Now", d.n("total"), true), Triple(d.text("compared_with") ?: "Before", d.n("before"), false))) {
      Box(Modifier.fillMaxWidth((v / top * p.value).toFloat().coerceIn(0.02f, 1f)).height(10.dp).background(if (on) Brush.horizontalGradient(listOf(theme.primary.copy(alpha = 0.5f), theme.primary)) else Brush.horizontalGradient(listOf(theme.lineStrong, theme.lineStrong)), CircleShape))
      Text(label, variant = Variant.Caption)
    }
  }
  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
    d.rows.filter { it.n("change") != 0.0 }.take(4).forEachIndexed { i, r ->
      Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        val icon = r.text("_icon")
        if (icon != null) Icon(icon, 16, r.tint(i)) else Box(Modifier.size(8.dp).background(r.tint(i), CircleShape))
        Text(r.name, Modifier.weight(1f), weight = 500, maxLines = 1)
        Chip(signed(r.n("change")), good(r.n("change")))
      }
    }
  }
}

@Composable
private fun InOut(d: JSONObject) {
  val saved = d.n("saved")
  Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
      Text(if (saved >= 0) "Kept" else "Overspent", variant = Variant.Caption)
      Big(abs(saved), if (saved >= 0) theme.success else theme.danger)
    }
    if (d.has("savings_rate_percent")) Ring((d.n("savings_rate_percent") / 100).toFloat(), "${enIN(d.n("savings_rate_percent"), 0, 0)}%", if (saved >= 0) theme.success else theme.danger, 68)
  }
  Readings(Triple("In", money(d.n("earned")), null), Triple("Out", money(d.n("spent")), null))
  if (d.rows.size in 2..12) CashFlowBars(d.rows.map { MonthFlow(it.name, it.n("earned"), it.n("total")) })
}

/** A progress ring with its figure inside. */
@Composable
private fun Ring(share: Float, label: String, color: Color, size: Int = 52) {
  val p = arrive()
  val track = theme.fill
  Box(Modifier.size(size.dp), Alignment.Center) {
    Canvas(Modifier.matchParentSize()) {
      val w = (size * 0.1f).dp.toPx()
      val box = Area(this.size.width - w, this.size.height - w)
      drawArc(track, 0f, 360f, false, Offset(w / 2, w / 2), box, style = Stroke(w))
      drawArc(color, -90f, 360f * share.coerceIn(0f, 1f) * p.value, false, Offset(w / 2, w / 2), box, style = Stroke(w, cap = StrokeCap.Round))
    }
    Text(label, variant = Variant.Small, weight = 600, tone = Tone.Default, align = TextAlign.Center, maxLines = 1, family = FontFigures)
  }
}

@Composable
private fun Entries(d: JSONObject) {
  Big(d.n("total"), if (d.text("_type") == "income") theme.success else null)
  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
    val rows = d.rows
    for (r in rows.take(6)) Dated(r.text("date"), r.name, listOfNotNull(r.text("category"), r.text("account")).joinToString(" · "), money(r.n("total")))
    val more = d.optInt("payments") - minOf(rows.size, 6)
    if (more > 0) Text("and $more more", variant = Variant.Caption)
  }
}

/** A small calendar tile, what it is, and how much. */
@Composable
private fun Dated(date: String?, title: String, sub: String, right: String) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
  val (day, month) = date?.let(::parseDate)?.let { dayMonth(it, false).split(' ', limit = 2) }?.takeIf { it.size == 2 } ?: listOf("–", "")
  Column(Modifier.size(40.dp).background(theme.primarySoft, RoundedCornerShape(12.dp)), Arrangement.Center, Alignment.CenterHorizontally) {
    Text(day, px = 14, line = 16, weight = 600, color = theme.primaryFg, family = FontFigures)
    Text(month, px = 9, line = 11, color = theme.primaryFg, maxLines = 1)
  }
  Column(Modifier.weight(1f)) {
    Text(title, weight = 500, maxLines = 1)
    if (sub.isNotEmpty()) Text(sub, variant = Variant.Caption, maxLines = 1)
  }
  Text(right, weight = 600, tabular = true, maxLines = 1)
}

@Composable
private fun Wealth(d: JSONObject) {
  Big(d.n("net_worth"))
  val owe = d.n("card_dues") + d.n("loans")
  val parts = listOf(Triple("Cash & banks", d.n("bank_cash_wallets"), theme.primary), Triple("Invested", d.n("investments"), theme.brass), Triple("You owe", owe, theme.danger))
  val all = parts.sumOf { max(it.second, 0.0) }
  if (all > 0) Row(Modifier.fillMaxWidth().height(10.dp), Arrangement.spacedBy(3.dp)) {
    for ((_, v, ink) in parts.filter { it.second > 0 }) Box(Modifier.weight((v / all).toFloat().coerceAtLeast(0.015f)).fillMaxHeight().background(ink, RoundedCornerShape(4.dp)))
  }
  Readings(*parts.map { (l, v, ink) -> Triple(l, money(v), ink.takeIf { l == "You owe" && v > 0 }) }.toTypedArray())
  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
    for (r in d.rows.filter { it.n("total") != 0.0 }.sortedByDescending { abs(it.n("total")) }.take(5)) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
      Text(r.name, Modifier.weight(1f), weight = 500, maxLines = 1)
      Text(money(r.n("total")), weight = 600, tabular = true, tone = if (r.optBoolean("owed")) Tone.Danger else Tone.Default)
    }
  }
}

@Composable
private fun Budgets(d: JSONObject) {
  if (d.rows.isEmpty()) Text("No budgets set yet.", variant = Variant.Muted)
  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp)) {
    for (r in d.rows.take(6)) Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
      val state = r.text("state") ?: "ok"
      Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Text(r.name, Modifier.weight(1f), weight = 500, maxLines = 1)
        Text(if (r.n("over") > 0) "${money(r.n("over"))} over" else "${money(r.n("left"))} left", variant = Variant.Small, weight = 600, tone = BUDGET_TEXT[state])
      }
      BudgetBar(if (r.n("limit") > 0) r.n("total") / r.n("limit") else 0.0, state)
      Text("${money(r.n("total"))} of ${money(r.n("limit"))}", variant = Variant.Caption, tabular = true)
    }
  }
}

@Composable
private fun Bills(d: JSONObject) {
  if (d.n("recurring_per_month") > 0) Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Text("Recurring, a month", variant = Variant.Caption)
    Big(d.n("recurring_per_month"))
  }
  val dues = d.optJSONArray("due").mapObjects { it }
  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
    if (dues.isNotEmpty()) for (r in dues.take(5)) Dated(r.text("date"), r.name, if (r.text("kind") == "expected") "Usually comes" else if (r.text("kind") == "matures") "Matures" else if (r.text("kind") == "arrives") "Paid to you" else "Due", if (r.has("total")) money(r.n("total")) else "")
    else for (r in d.rows.take(5)) Dated(r.text("next"), r.name, (r.text("every") ?: "").replaceFirstChar { it.uppercase() }, money(r.n("total")))
  }
}

@Composable
private fun Holdings(d: JSONObject) {
  val gain = d.n("total") - d.n("put_in")
  Big(d.n("total"))
  Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
    Chip("${if (gain >= 0) "+" else "−"}${money(abs(gain))}${if (d.n("put_in") > 0) " · ${pct(gain / d.n("put_in") * 100)}" else ""}", if (gain == 0.0) null else gain > 0)
    Text("on ${money(d.n("put_in"))}", variant = Variant.Small, maxLines = 1)
  }
  Bars(d.rows)
}

@Composable
private fun Goals(d: JSONObject) {
  if (d.rows.isEmpty()) Text("No goals yet.", variant = Variant.Muted)
  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp)) {
    for (r in d.rows.take(5)) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
      val share = if (r.n("target") > 0) (r.n("total") / r.n("target")).toFloat().coerceIn(0f, 1f) else 0f
      Ring(share, "${Math.round(share * 100)}%", if (r.optBoolean("late")) theme.danger else theme.primary)
      Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
        Text(r.name, weight = 500, maxLines = 1)
        Text("${money(r.n("total"))} of ${money(r.n("target"))}", variant = Variant.Small, tabular = true)
        val need = r.n("needed_per_month")
        if (share >= 1f) Text("Reached", variant = Variant.Caption, tone = Tone.Success) else if (need > 0) Text("${money(need)} a month to get there", variant = Variant.Caption, tone = Tone.Brass)
      }
    }
  }
}
