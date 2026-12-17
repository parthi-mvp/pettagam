package com.pettagam.app.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pettagam.app.components.AccountCard
import com.pettagam.app.components.CashFlowBars
import com.pettagam.app.components.LoanPanel
import com.pettagam.app.components.MonthFlow
import com.pettagam.app.components.MonthSpendBars
import com.pettagam.app.components.MonthValue
import com.pettagam.app.components.RankedShares
import com.pettagam.app.components.TxnList
import com.pettagam.app.components.topShares
import com.pettagam.app.db.Account
import com.pettagam.app.db.Db
import com.pettagam.app.db.Transaction
import com.pettagam.app.db.TxnRow
import com.pettagam.app.db.accountBalances
import com.pettagam.app.db.creditOn
import com.pettagam.app.db.getAccount
import com.pettagam.app.db.getSetting
import com.pettagam.app.db.isCardLike
import com.pettagam.app.db.isLiability
import com.pettagam.app.db.listTransactions
import com.pettagam.app.db.useLiveQuery
import com.pettagam.app.lib.dayMonth
import com.pettagam.app.lib.money
import com.pettagam.app.lib.monthLabel
import com.pettagam.app.lib.monthRange
import com.pettagam.app.lib.nextMonthDay
import com.pettagam.app.nav.Params
import com.pettagam.app.nav.StackOptions
import com.pettagam.app.nav.router
import com.pettagam.app.reports.CardStatement
import com.pettagam.app.reports.CategorySlice
import com.pettagam.app.reports.cardStatements
import com.pettagam.app.reports.categoryBreakdown
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.Empty
import com.pettagam.app.ui.MonthSwitcher
import com.pettagam.app.ui.Panel
import com.pettagam.app.ui.Reading
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.SectionTitle
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Variant
import kotlin.math.max

/** What went into an account (or off a card's due) and out of it, transfers included. */
internal fun flowOf(rows: List<Transaction>, accountId: String): Pair<Double, Double> {
  val (into, out) = rows.partition { it.creditOn(accountId) }
  return into.sumOf { it.amount } to out.sumOf { it.amount }
}

private class About(val account: Account?, val balance: Double, val card: CardStatement?, val checked: Long?, val months: List<MonthFlow>, val spent: List<MonthValue>)

private suspend fun about(db: Db, id: String): About {
  val a = getAccount(db, id)
  val rows = listTransactions(db, from = monthRange(-5).start, accountId = id, limit = 10_000).map { it.txn }
  val months = (-5..0).map { off -> monthRange(off).let { r -> monthLabel(r.start) to rows.filter { it.date >= r.start && it.date < r.end } } }
  return About(
    a, accountBalances(db)[id] ?: 0.0, if (a != null && isCardLike(a.type)) cardStatements(db).find { it.id == id } else null,
    getSetting(db, statementKey(id))?.toLongOrNull(),
    months.map { (label, l) -> flowOf(l, id).let { (into, out) -> MonthFlow(label, into, out) } },
    months.map { (label, l) -> MonthValue(label, l.filter { it.type == "expense" }.sumOf { it.amount }) },
  )
}

private class Month(val rows: List<TxnRow>, val shares: List<CategorySlice>, val end: Double)

/** One account: its card, what stands open on it, how it has moved, and a month at a time of where the money went. */
@Composable
fun AccountScreen(p: Params) {
  val id = p["id"] ?: return
  var offset by rememberSaveable { mutableIntStateOf(0) }
  val range = monthRange(offset)
  val about = useLiveQuery(listOf("accounts", "transactions", "categories"), id) { about(it, id) }.data
  val month = useLiveQuery(listOf("accounts", "transactions", "categories"), id, range.start) { db ->
    Month(listTransactions(db, range.start, range.end, id, limit = 5000), categoryBreakdown(db, range.start, range.end, accountId = id), accountBalances(db, range.end)[id] ?: 0.0)
  }.data
  val a = about?.account

  StackOptions(title = a?.name ?: "Account", headerRight = if (a == null) null else ({
    Button("Edit", { router.push("/account-form", "id" to id) }, size = ButtonSize.Sm, variant = ButtonVariant.Tinted, icon = "settings")
  }))

  Screen {
    if (about == null) return@Screen
    if (a == null) {
      Empty("This account was deleted.", art = "accounts")
      return@Screen
    }
    val card = isCardLike(a.type)
    val owes = isLiability(a.type)
    AccountCard(account = a, balance = about.balance, width = (LocalConfiguration.current.screenWidthDp - 32).dp)

    Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.spacedBy(10.dp)) {
      Button("Add entry", { router.push("/transaction-form", "accountId" to id) }, Modifier.weight(1f), icon = "plus")
      if (a.type == "bank" || a.type == "overdraft" || a.type == "credit_card") Button("Check statement", { router.push("/statement") }, Modifier.weight(1f), variant = ButtonVariant.Secondary)
    }
    about.checked?.let { Text("Matched the bank on ${dayMonth(it - 1)}", Modifier.padding(horizontal = 4.dp), Variant.Caption) }

    if (card) CardFacts(a, about.balance, about.card)
    val emi = a.emi
    if (a.type == "loan" && about.balance > 0 && emi != null && emi > 0) {
      SectionTitle("Payoff")
      LoanPanel(outstanding = about.balance, rate = a.interestRate ?: 0.0, emi = emi)
    }

    // A card's months are what was spent on it; other accounts', what came in against what went out. What's owed isn't "kept".
    if ((card || !owes) && about.months.any { it.income > 0 || it.expense > 0 }) {
      SectionTitle(if (card) "Spent, last 6 months" else "In and out, last 6 months")
      Panel { if (card) MonthSpendBars(about.spent) else CashFlowBars(about.months, "Money out") }
    }

    SectionTitle("Month by month")
    MonthSwitcher(offset) { offset = it }
    val m = month ?: return@Screen
    val (into, out) = flowOf(m.rows.map { it.txn }, id)
    Panel {
      Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
        Reading(if (card) "Paid or refunded" else if (owes) "Paid" else "Money in", money(into), Modifier.weight(1f), if (into > 0) theme.success else null)
        Reading(if (card) "Spent" else if (owes) "Added" else "Money out", money(out), Modifier.weight(1f))
        Reading(if (offset == 0) (if (owes) "Owed now" else "Balance now") else if (owes) "Owed at the end" else "Balance at the end", money(m.end), Modifier.weight(1f))
      }
    }
    val spent = m.shares.sumOf { it.total }
    if (spent > 0) {
      SectionTitle("Where it went")
      Panel { RankedShares(topShares(m.shares), spent) }
    }
    SectionTitle("Entries", detail = if (m.rows.isEmpty()) null else "${m.rows.size}")
    if (m.rows.isEmpty()) Text("Nothing on this account in this month.", Modifier.fillMaxWidth().padding(vertical = 12.dp), Variant.Small, align = TextAlign.Center)
    else TxnList(m.rows)
  }
}

/** A card's limit, bill dates, and the billing cycle that's running. */
@Composable
private fun CardFacts(a: Account, owed: Double, s: CardStatement?) {
  val limit = a.creditLimit?.takeIf { it > 0 }
  val due = a.dueDay?.takeIf { it > 0 }
  val open = s?.open
  if (limit == null && due == null && open == null) return
  Panel(gap = 16.dp) {
    if (limit != null) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
      Reading("Available", money(limit - owed), Modifier.weight(1f))
      Reading("Limit", money(limit), Modifier.weight(1f))
      Reading("Used", "${(max(0.0, owed) / limit * 100).toInt()}%", Modifier.weight(1f), if (owed > limit) theme.danger else null)
    }
    if (open != null || due != null) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
      if (open != null) {
        Reading("This cycle", money(open.total), Modifier.weight(1f))
        Reading("Next statement", dayMonth(open.statement, false), Modifier.weight(1f))
      }
      if (due != null) Reading("Pay by", dayMonth(nextMonthDay(due), false), Modifier.weight(1f))
    }
  }
}
