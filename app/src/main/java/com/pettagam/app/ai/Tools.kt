package com.pettagam.app.ai

import com.pettagam.app.budget.budgetOverview
import com.pettagam.app.db.ACCOUNT_TYPE_LABELS
import com.pettagam.app.db.Db
import com.pettagam.app.db.INVESTMENT_TYPE_LABELS
import com.pettagam.app.db.accountBalances
import com.pettagam.app.db.dbl
import com.pettagam.app.db.goalOf
import com.pettagam.app.db.int
import com.pettagam.app.db.isLiability
import com.pettagam.app.db.listAccounts
import com.pettagam.app.db.listCategories
import com.pettagam.app.db.hasKnownValue
import com.pettagam.app.db.listInvestmentEntries
import com.pettagam.app.db.listInvestments
import com.pettagam.app.db.long
import com.pettagam.app.db.returnOf
import com.pettagam.app.db.str
import com.pettagam.app.lib.PAYOUTS
import com.pettagam.app.lib.calendarOf
import com.pettagam.app.lib.dateSpan
import com.pettagam.app.lib.detailLabels
import com.pettagam.app.lib.enIN
import com.pettagam.app.lib.nextDue
import com.pettagam.app.lib.parseDetails
import com.pettagam.app.lib.goalProgress
import com.pettagam.app.lib.monthLabel
import com.pettagam.app.lib.monthRange
import com.pettagam.app.lib.parseDate
import com.pettagam.app.reminders.collectDues
import com.pettagam.app.reminders.visibleRecurring
import com.pettagam.app.reports.cardStatements
import com.pettagam.app.reports.monthlyTrend
import com.pettagam.app.reports.netWorth
import com.pettagam.app.sms.viaLabel
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

/*
 * What the assistant may look up (and entries it may prepare, never save: ai/Drafts.kt). Lookups are read-only, run on the phone, over the same rules as the Reports screen
 * (expenses only for spending; transfers never count). The AI picks a lookup and its filters, never SQL.
 *
 * Every result is kept as "r1", "r2"… A report points at those ("r1.total", "r2.rows"), so its figures and
 * charts are the app's own numbers; anything the AI typed itself is marked as an estimate.
 */

private fun ymd(ms: Long) = SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH).format(Date(ms))
private fun rupees(n: Double) = Math.round(n)
private fun obj(vararg p: Pair<String, Any?>) = JSONObject().apply { for ((k, v) in p) if (v != null) put(k, v) }
private val DIGITS = Regex("\\d{4,}")

/** Names and notes as the AI sees them: account, card and phone digits masked. */
internal fun mask(s: String?) = s?.replace(DIGITS, "••")

val PREPARES = setOf("prepare_transaction", "prepare_investment_entry", "prepare_new_investment", "prepare_account", "prepare_budget", "prepare_goal")

/** A mistake in the AI's call; the message goes back to it so it can try again. */
class ToolError(message: String) : Exception(message)

private fun enumOf(vararg v: String) = JSONObject().put("type", "string").put("enum", JSONArray(v.toList()))
private fun string(d: String) = JSONObject().put("type", "string").put("description", d)
private fun number(d: String) = JSONObject().put("type", "number").put("description", d)
private fun tool(name: String, description: String, props: JSONObject, vararg required: String) = JSONObject().put("type", "function").put(
  "function",
  JSONObject().put("name", name).put("description", description)
    .put("parameters", JSONObject().put("type", "object").put("properties", props).put("required", JSONArray(required.toList()))),
)

private fun filters() = JSONObject()
  .put("type", enumOf("expense", "income")).put("from", string("First day, YYYY-MM-DD")).put("to", string("Last day (included), YYYY-MM-DD"))
  .put("category", string("Exact category name")).put("merchant", string("Part of the merchant's name")).put("account", string("Exact account name"))
  .put("tag", string("Exact tag")).put("min_amount", number("Only entries of at least this many rupees"))

/** Entries one answer can prepare from attached files. */
internal const val MAX_FROM_FILES = 30

fun toolSpecs(transactions: Boolean, files: Boolean = false): JSONArray = JSONArray().apply {
  if (files) put(tool("open_statement", "Hand the attached bank or card statement (or long list of payments) to the app's statement reader. It adds the account if it's new, finds every payment, and checks them against the statement's own totals.", JSONObject()))
  put(tool("query_money", "Total spending or income between two days, optionally filtered, and split by group_by. Rows are biggest first (months and days in date order).",
    filters().put("group_by", enumOf("none", "category", "merchant", "payment_method", "account", "tag", "month", "day")).put("limit", number("Most rows to return, default 15")), "type", "from", "to", "group_by"))
  put(tool("compare_periods", "Compare spending or income between two periods, by category or merchant, biggest change first.",
    filters().put("compare_from", string("First day of the earlier period")).put("compare_to", string("Last day of the earlier period")).put("group_by", enumOf("category", "merchant")),
    "type", "from", "to", "compare_from", "compare_to", "group_by"))
  put(tool("money_in_out", "Earned, spent and saved for each month from one day to another. Use for cash flow, savings and trends.", JSONObject().put("from", string("YYYY-MM-DD")).put("to", string("YYYY-MM-DD")), "from", "to"))
  if (transactions) put(tool("list_transactions", "Individual entries, newest or biggest first.", filters().put("sort", enumOf("newest", "biggest")).put("limit", number("Default 20, at most 50")), "type", "from", "to"))
  put(tool("accounts_and_net_worth", "Balances of all accounts, card cycles, and net worth. For cards and loans the balance is what is owed.", JSONObject()))
  put(tool("budgets", "Budgets and how much is used in a month.", JSONObject().put("month", string("YYYY-MM")), "month"))
  put(tool("bills_and_subscriptions", "Dues coming up and recurring payments.", JSONObject()))
  put(tool("investments", "Every investment: put in, value, gain, yearly return, maturity.", JSONObject()))
  put(tool("goals", "Savings goals and what each needs per month.", JSONObject()))
  val later = string("YYYY-MM-DD, default today")
  val asked = JSONObject().put("type", "boolean").put("description", "true once you have asked the user for the recommended details, or they said to skip")
  val corrects = JSONObject().put("type", "integer").put("description", "Only when this corrects an entry you prepared: that entry's number, so it is dropped")
  put(tool("prepare_transaction", "Prepare an expense, income or transfer between the user's accounts, for them to check and save. Paying a credit card bill is a transfer to the card.",
    JSONObject().put("type", enumOf("expense", "income", "transfer")).put("amount", number("Rupees")).put("account", string("Exact account name: paid from, or received in for income"))
      .put("to_account", string("Transfers: exact account name it goes to")).put("category", string("Exact category name that fits; leave out for transfers")).put("merchant", string("Who was paid, or who paid"))
      .put("note", string("Anything else worth keeping")).put("date", later).put("asked", asked).put("corrects", corrects), "type", "amount", "account"))
  put(tool("prepare_investment_entry", "Prepare money put into or taken out of an investment the user already has, for them to check and save. With an account it also moves that account's balance.",
    JSONObject().put("investment", string("Exact investment name")).put("kind", string("buy, contribution (SIP or installment), sell, payout (maturity), dividend or interest")).put("amount", number("Rupees"))
      .put("units", number("Units, shares or grams, when said")).put("account", string("Exact account name it was paid from or received in")).put("date", later).put("note", string("Anything else worth keeping")).put("asked", asked).put("corrects", corrects),
    "investment", "kind", "amount"))
  put(tool("prepare_new_investment", "Prepare a NEW investment the user doesn't have in the app yet (an FD, RD, fund, stock, gold, PPF…), for them to check and save. Pass only what the user said; leave the rest out.",
    JSONObject().put("type", enumOf(*CREATABLE.toTypedArray())).put("amount", number("Rupees put in so far: the deposit, or the first installment")).put("institution", string("Bank, fund house, broker or insurer"))
      .put("name", string("Only if the user gave it a name, or for a fund or stock its name")).put("interest_rate", number("% a year, like 7.1")).put("start_date", string("YYYY-MM-DD, default today"))
      .put("tenure_months", number("How long it runs, in months: 1 year = 12")).put("tenure_days", number("Extra days, like 444 days")).put("maturity_date", string("YYYY-MM-DD, only if the user gave the date itself"))
      
      .put("payments", JSONObject().put("type", "array").put("description", "Payments or purchases already made, when a document lists them. The app adds them up.").put("items", JSONObject().put("type", "object").put("required", JSONArray(listOf("date", "amount")))
        .put("properties", JSONObject().put("date", string("YYYY-MM-DD")).put("amount", number("Rupees paid, as printed")).put("units", number("Units bought with it")))))
      .put("payouts", JSONObject().put("type", "array").put("description", "Money it has already paid to the user while it runs (survival or income benefit, cash bonus, interest, dividend). Never mixed into payments").put("items", JSONObject().put("type", "object").put("required", JSONArray(listOf("date", "amount")))
        .put("properties", JSONObject().put("date", string("YYYY-MM-DD")).put("amount", number("Rupees received, as printed")))))
      .put("income_amount", number("Rupees it will pay the user each time from now on (interest, rent, pension, a policy's benefit), only if stated. The app works out interest from the rate by itself")).put("income_every_months", number("1, 3, 6 or 12")).put("next_income_date", string("Next such payment to the user, YYYY-MM-DD, if stated"))
      .put("regular_payments_in_all", number("How many regular payments there are from first to last, like 15 for a 15-year yearly premium. The app works out the last date"))
      .put("last_payment_date", string("The final regular payment, YYYY-MM-DD, when they stop before maturity")).put("maturity_amount", number("What the document says it pays at maturity, in full. Never work it out"))
      .put("details", JSONObject().put("type", "array").put("description", "Other facts from a document, up to 12, like ${listOf("lic", "fd", "mutual_fund").flatMap(::detailLabels).joinToString(", ")}, nominee, surrender value").put("items", JSONObject().put("type", "object").put("required", JSONArray(listOf("label", "value")))
        .put("properties", JSONObject().put("label", string("1 to 3 words")).put("value", string("As printed; amounts like ₹24,80,000")))))
      .put("interest_paid", enumOf(*PAYOUTS.map { it.value }.toTypedArray())).put("units", number("Units, shares or grams bought")).put("regular_amount", number("SIP, RD installment or premium, if it repeats"))
      .put("regular_every_months", number("1, 3, 6 or 12")).put("next_date", string("Next regular payment, YYYY-MM-DD")).put("purity", enumOf("24K", "22K", "18K", "999", "925")).put("tax_saver", JSONObject().put("type", "boolean").put("description", "5-year tax-saver FD, or ELSS fund"))
      .put("account", string("Exact account name it was paid from, when said")).put("note", string("Anything else worth keeping")).put("asked", asked).put("corrects", corrects),
    "type", "amount"))
  put(tool("prepare_account", "Prepare a new account: bank, card, wallet, cash, loan, or money lent to / borrowed from a person.",
    JSONObject().put("type", enumOf(*ACCOUNT_TYPE_LABELS.keys.toTypedArray())).put("institution", string("Bank or company, or the person for lent / borrowed")).put("name", string("Only if the user gave it its own name"))
      .put("balance", number("Balance now; for cards and loans the amount owed now")).put("last4", string("Last 4 digits of the account or card")).put("balance_date", string("Only from a document: the day that balance was true, YYYY-MM-DD")).put("debit_card_last4", string("Bank accounts: the debit card's last 4"))
      .put("credit_limit", number("Cards")).put("statement_day", number("Cards: day of the month")).put("due_day", number("Cards: payment due day. Loans: EMI day")).put("interest_rate", number("Loans: % a year")).put("emi", number("Loans: monthly EMI"))
      .put("network", enumOf("visa", "mastercard", "rupay", "amex", "diners", "discover", "maestro", "unionpay")).put("note", string("Anything else worth keeping")).put("asked", asked).put("corrects", corrects),
    "type"))
  put(tool("prepare_budget", "Prepare a monthly spending limit for a category or for all spending. If that budget exists, this changes it.",
    JSONObject().put("amount", number("Rupees a month")).put("category", string("Exact expense category name")).put("overall", JSONObject().put("type", "boolean").put("description", "true for all spending together")).put("corrects", corrects), "amount"))
  put(tool("prepare_goal", "Prepare a new savings goal.",
    JSONObject().put("name", string("What it is for")).put("amount", number("Rupees to reach")).put("target_date", string("YYYY-MM-DD; for just a month, its last day")).put("saved_so_far", number("Rupees already saved"))
      .put("saved_in_account", string("Exact account name, if its balance is what counts")).put("note", string("Anything else worth keeping")).put("asked", asked).put("corrects", corrects), "name", "amount"))
  val figure = JSONObject().put("type", "object").put("required", JSONArray(listOf("label"))).put(
    "properties",
    JSONObject().put("label", string("Short label")).put("ref", string("Where the number is in an earlier result, like r1.total or r2.rows.0.total")).put("value", number("Only for a number you worked out yourself; shown as an estimate"))
      .put("unit", enumOf("money", "count", "percent")),
  )
  val chart = JSONObject().put("type", "object").put("required", JSONArray(listOf("title", "type", "ref"))).put(
    "properties",
    JSONObject().put("title", string("Chart title")).put("type", enumOf("shares", "bars", "flow")).put("ref", string("Rows in an earlier result, like r2.rows"))
      .put("value", string("Row field to draw, default total")),
  )
  fun list(item: JSONObject, d: String) = JSONObject().put("type", "array").put("items", item).put("description", d)
  put(tool("make_report", "Show the user a report. Look the data up first. Use only when they ask for a report, an analysis or a review.",
    JSONObject().put("title", string("Report title")).put("period", string("What it covers, like October 2026"))
      .put("figures", list(figure, "2 to 6 key numbers")).put("charts", list(chart, "1 to 3 charts: shares = parts of a whole, bars = per month or item, flow = money in and out per month, only for money_in_out rows"))
      .put("findings", list(JSONObject().put("type", "string"), "2 to 5 short findings")).put("suggestions", list(JSONObject().put("type", "string"), "1 to 4 practical suggestions")),
    "title", "period", "figures", "charts", "findings", "suggestions"))
}

/** One question's lookups: runs them and remembers their results for the report. */
class Lookups(private val db: Db, private val transactions: Boolean, private val notes: Boolean, private val now: Long = System.currentTimeMillis(),
  /** A document or photo is in view. */ val files: Boolean = false,
  /** It came with this very question: what it doesn't say is listed on the cards instead of asked first. */ private val justAttached: Boolean = false,
  /** Entries prepared in this chat's earlier answers. */ earlier: List<EntryDraft> = emptyList(),
) {
  private val results = LinkedHashMap<String, JSONObject>()
  private val cards = LinkedHashMap<String, AnswerCard>()

  /** The results to draw under the answer: the ones the AI named (at most 2), or the last one when it named none. Empty results have no card. */
  fun cardsFor(ids: List<String>?): List<AnswerCard> = if (ids == null) listOfNotNull(cards.values.lastOrNull()) else ids.mapNotNull { cards[it] }.distinct().take(2)
  var report: Report? = null
    private set

  /** Entries prepared in this answer, for the user to save. */
  var drafts = emptyList<EntryDraft>()
    private set

  /** The files go to the statement reader. */
  var statement = false
    private set

  /** Ids of entries from earlier answers that these correct. */
  val replaced = mutableSetOf<String>()

  /** Every entry prepared in this chat, in order: its number is its place, from 1. */
  private val numbered = earlier.map { it.id }.toMutableList()

  private suspend fun prepare(name: String, a: JSONObject): String {
    val most = if (files) MAX_FROM_FILES else 5
    if (drafts.size >= most) throw ToolError("At most $most entries at a time: let the user save these first")
    if (justAttached) a.put("asked", true)
    val d = when (name) {
      "prepare_transaction" -> draftTransaction(db, a, now)
      "prepare_new_investment" -> draftNewInvestment(db, a, now)
      "prepare_account" -> draftAccount(db, a, now)
      "prepare_budget" -> draftBudget(db, a, now)
      "prepare_goal" -> draftGoal(db, a, now)
      else -> draftInvestmentEntry(db, a, now)
    }
    val corrects = a.optInt("corrects", 0)
    if (corrects > 0) {
      val old = numbered.getOrNull(corrects - 1) ?: throw ToolError("There is no prepared entry number $corrects")
      if (drafts.none { it.id == old }) replaced += old
      drafts = drafts.filter { it.id != old }
    }
    drafts = drafts + d
    numbered += d.id
    return obj(
      "prepared" to true, "number" to numbered.size, "name" to mask(d.title), "date" to ymd(d.date).takeIf { !d.isRecord }, "similar_entry_exists" to d.duplicate.takeIf { it }, "matures" to d.create?.maturity?.let(::ymd), "payments_added_up" to d.create?.payments?.takeIf { it.isNotEmpty() }?.let { "${it.size} payments, ₹${enIN(d.amount, 0, 2)}" }, "payouts_added_up" to d.create?.payouts?.takeIf { it.isNotEmpty() }?.let { p -> "${p.size} payouts, ₹${enIN(p.sumOf { it.amount }, 0, 2)}" }, "estimated_at_maturity" to d.atMaturity()?.let(::rupees),
      "not_set" to d.missing.takeIf { it.isNotEmpty() }?.joinToString(", "), "changes_existing_budget_of" to d.fields["was"],
      "note" to "The user sees it as a card with a Save button. It is NOT saved yet: ask them to check it and tap Save. Don't repeat every detail.",
    ).toString()
  }

  /** Runs a lookup; the returned text is what the AI reads. Wrong arguments come back as an "error". */
  suspend fun run(name: String, args: JSONObject): String = try {
    if (name == "make_report") makeReport(args)
    else if (name == "open_statement") {
      if (!files) throw ToolError("No file is attached")
      statement = true
      obj("ready" to true, "note" to "The user sees a button that opens the statement reader. Nothing is added yet: tell them to tap it. Don't prepare its payments or account yourself.").toString()
    }
    else if (name in PREPARES) prepare(name, args)
    else {
      val r = lookup(name, args)
      val id = "r${results.size + 1}"
      results[id] = r
      if (r.optLong("total", 1) != 0L || (r.optJSONArray("rows")?.length() ?: 0) > 0) cards[id] = AnswerCard(name, title(name, args), r)
      forAi(r).put("ref", id).toString()
    }
  } catch (e: ToolError) {
    obj("error" to e.message).toString()
  }

  private fun title(name: String, a: JSONObject): String = when (name) {
    "query_money", "compare_periods", "list_transactions" ->
      a.text("merchant") ?: a.text("category") ?: a.text("tag") ?: a.text("account") ?: if (a.optString("type") == "income") "Income" else "Spending"
    "money_in_out" -> "Money in and out"
    "accounts_and_net_worth" -> "Net worth"
    "budgets" -> "Budgets"
    "bills_and_subscriptions" -> "Bills and subscriptions"
    "investments" -> "Investments"
    "goals" -> "Goals"
    else -> ""
  }

  private suspend fun lookup(name: String, a: JSONObject): JSONObject = when (name) {
    "query_money" -> queryMoney(a)
    "compare_periods" -> comparePeriods(a)
    "money_in_out" -> inOut(a)
    "list_transactions" -> if (transactions) listEntries(a) else throw ToolError("The user hasn't allowed single transactions. Use query_money.")
    "accounts_and_net_worth" -> accounts()
    "budgets" -> budgets(a)
    "bills_and_subscriptions" -> bills()
    "investments" -> investments()
    "goals" -> goals()
    else -> throw ToolError("No such lookup: $name")
  }

  /** Keys starting with "_" (colours, icons) are for our cards and charts only: leave them out of what the AI reads. */
  private fun forAi(r: JSONObject): JSONObject {
    val c = JSONObject(r.toString())
    for (o in listOf(c) + c.optJSONArray("rows").mapObjects { it }) o.keys().asSequence().filter { it.startsWith("_") }.toList().forEach { o.remove(it) }
    return c
  }

  private class Span(val from: Long, val to: Long) // `to` is exclusive

  private fun span(a: JSONObject, fromKey: String = "from", toKey: String = "to"): Span {
    val from = parseDate(a.optString(fromKey)) ?: throw ToolError("$fromKey must be a date like 2026-10-01")
    val last = parseDate(a.optString(toKey)) ?: throw ToolError("$toKey must be a date like 2026-10-31")
    if (last < from) throw ToolError("$toKey is before $fromKey")
    return Span(from, calendarOf(last).apply { add(Calendar.DAY_OF_MONTH, 1) }.timeInMillis)
  }

  private class Where(val sql: String, val params: List<Any?>)

  private suspend fun where(a: JSONObject, s: Span): Where {
    val type = a.optString("type")
    if (type != "expense" && type != "income") throw ToolError("type must be expense or income")
    val sql = StringBuilder("t.deleted = 0 AND t.type = ? AND t.date >= ? AND t.date < ?")
    val p = mutableListOf<Any?>(type, s.from, s.to)
    a.text("category")?.let { c ->
      if (c.equals("Uncategorised", true)) sql.append(" AND c.id IS NULL")
      else {
        val names = listCategories(db).map { it.name }
        if (names.none { it.equals(c, true) }) throw ToolError("No category \"$c\". Categories: ${names.distinct().joinToString(", ")}")
        sql.append(" AND lower(c.name) = lower(?)"); p += c
      }
    }
    a.text("merchant")?.let { sql.append(" AND t.merchant LIKE ? ESCAPE '\\'"); p += "%${it.replace(Regex("[\\\\%_]")) { m -> "\\" + m.value }}%" }
    a.text("account")?.let { n ->
      // The AI only knows masked names, so match on those.
      val ids = listAccounts(db).filter { mask(it.name).equals(n, true) || it.name.equals(n, true) }.map { it.id }
      if (ids.isEmpty()) throw ToolError("No account \"$n\". Accounts: ${listAccounts(db).joinToString(", ") { mask(it.name) ?: "" }}")
      sql.append(" AND t.account_id IN (${ids.joinToString(",") { "?" }})"); p.addAll(ids)
    }
    a.text("tag")?.let { sql.append(" AND EXISTS (SELECT 1 FROM json_each(CASE WHEN json_valid(t.tags) THEN t.tags ELSE '[]' END) WHERE lower(value) = lower(?))"); p += it }
    a.optDouble("min_amount", 0.0).takeIf { it > 0 }?.let { sql.append(" AND t.amount >= ?"); p += it }
    return Where(sql.toString(), p)
  }

  private val from = "FROM transactions t LEFT JOIN categories c ON c.id = t.category_id LEFT JOIN accounts a ON a.id = t.account_id"

  private suspend fun grouped(group: String, w: Where): List<JSONObject> {
    val tags = ", json_each(CASE WHEN json_valid(t.tags) THEN t.tags ELSE '[]' END) j"
    val (name, by, join) = when (group) {
      "category" -> Triple("COALESCE(c.name, 'Uncategorised')", "t.category_id", "")
      "merchant" -> Triple("COALESCE(t.merchant, 'No name')", "lower(t.merchant)", "")
      "payment_method" -> Triple("t.via", "t.via", "")
      "account" -> Triple("COALESCE(a.name, 'Other')", "t.account_id", "")
      "tag" -> Triple("MIN(j.value)", "lower(j.value)", tags)
      "month" -> Triple("strftime('%Y-%m', t.date / 1000, 'unixepoch', 'localtime')", "1", "")
      "day" -> Triple("strftime('%Y-%m-%d', t.date / 1000, 'unixepoch', 'localtime')", "1", "")
      else -> throw ToolError("Unknown group_by: $group")
    }
    val order = if (group == "month" || group == "day") "name" else "total DESC"
    return db.all("SELECT $name AS name, SUM(t.amount) AS total, COUNT(*) AS n, c.color AS color, c.icon AS icon $from$join WHERE ${w.sql} GROUP BY $by ORDER BY $order", w.params).map {
      val label = when (group) {
        "payment_method" -> viaLabel(it.str("name")) ?: "Not recorded"
        else -> mask(it.str("name")).takeIf { group == "merchant" || group == "account" || group == "tag" } ?: it.str("name") ?: ""
      }
      obj("name" to label, "total" to rupees(it.dbl("total") ?: 0.0), "payments" to it.int("n"), "_color" to it.str("color").takeIf { group == "category" }, "_icon" to it.str("icon").takeIf { group == "category" })
    }
  }

  private fun limit(a: JSONObject, default: Int, max: Int) = a.optInt("limit", default).coerceIn(1, max)

  private suspend fun queryMoney(a: JSONObject): JSONObject {
    val s = span(a)
    val w = where(a, s)
    val sum = db.first("SELECT COALESCE(SUM(t.amount), 0) AS total, COUNT(*) AS n $from WHERE ${w.sql}", w.params)
    val total = sum?.dbl("total") ?: 0.0
    val days = Math.round((minOf(s.to, now) - s.from) / 86_400_000.0).coerceAtLeast(1)
    val out = obj("period" to dateSpan(s.from, s.to - 1), "total" to rupees(total), "payments" to (sum?.int("n") ?: 0), "average_per_day" to rupees(total / days))
    val group = a.optString("group_by", "none")
    out.put("_group", group).put("_type", a.optString("type"))
    if (group != "none" && group.isNotEmpty()) {
      var rows = grouped(group, w)
      if (group == "month") rows = fillMonths(rows, s)
      if (group == "day" && s.to - s.from <= 63 * 86_400_000L) rows = fillDays(rows, s)
      val keep = if (group == "month") 36 else if (group == "day") 62 else limit(a, 15, 40)
      out.put("rows", JSONArray(rows.take(keep)))
      if (rows.size > keep) out.put("rows_left_out", rows.size - keep)
    }
    return out
  }

  /** Months with nothing spent still belong on a chart. */
  private fun fillMonths(rows: List<JSONObject>, s: Span): List<JSONObject> {
    val by = rows.associateBy { it.getString("name") }
    val out = mutableListOf<JSONObject>()
    val c = calendarOf(s.from).apply { set(Calendar.DAY_OF_MONTH, 1) }
    while (c.timeInMillis < s.to && out.size < 120) {
      val r = by[ymd(c.timeInMillis).take(7)] ?: obj("total" to 0L, "payments" to 0)
      out += r.put("name", monthLabel(c.timeInMillis))
      c.add(Calendar.MONTH, 1)
    }
    return out
  }

  /** Every day up to today, spent or not, so a chart's columns line up with the dates. */
  private fun fillDays(rows: List<JSONObject>, s: Span): List<JSONObject> {
    val by = rows.associateBy { it.getString("name") }
    val c = calendarOf(s.from)
    val out = mutableListOf<JSONObject>()
    while (c.timeInMillis < minOf(s.to, maxOf(now, s.from + 1))) {
      val d = ymd(c.timeInMillis)
      out += by[d] ?: obj("name" to d, "total" to 0L, "payments" to 0)
      c.add(Calendar.DAY_OF_MONTH, 1)
    }
    return out + rows.filter { it.getString("name") > (out.lastOrNull()?.getString("name") ?: "") } // entries dated ahead
  }

  private suspend fun comparePeriods(a: JSONObject): JSONObject {
    val now_ = span(a)
    val before = span(a, "compare_from", "compare_to")
    val group = a.optString("group_by", "category")
    val cur = grouped(group, where(a, now_))
    val old = grouped(group, where(a, before))
    fun total(l: List<JSONObject>) = l.sumOf { it.getLong("total") }
    val rows = (cur + old).distinctBy { it.getString("name").lowercase() }.map { r ->
      fun of(l: List<JSONObject>) = l.filter { it.getString("name").equals(r.getString("name"), true) }.sumOf { it.getLong("total") }
      val n = of(cur); val b = of(old)
      obj("name" to r.getString("name"), "total" to n, "before" to b, "change" to n - b, "_color" to r.opt("_color"), "_icon" to r.opt("_icon"))
    }.sortedByDescending { Math.abs(it.getLong("change")) }
    val t = total(cur); val tb = total(old)
    return obj(
      "period" to dateSpan(now_.from, now_.to - 1), "compared_with" to dateSpan(before.from, before.to - 1), "total" to t, "before" to tb, "change" to t - tb,
      "change_percent" to if (tb > 0) Math.round((t - tb) * 1000.0 / tb) / 10.0 else null, "rows" to JSONArray(rows.take(20)), "_type" to a.optString("type"),
    )
  }

  private suspend fun inOut(a: JSONObject): JSONObject {
    val s = span(a)
    val f = calendarOf(s.from); val l = calendarOf(s.to - 1)
    val months = (l.get(Calendar.YEAR) - f.get(Calendar.YEAR)) * 12 + l.get(Calendar.MONTH) - f.get(Calendar.MONTH) + 1
    if (months > 36) throw ToolError("At most 36 months")
    val rows = monthlyTrend(db, months, s.to - 1)
    val earned = rows.sumOf { it.income }; val spent = rows.sumOf { it.expense }
    return obj(
      "earned" to rupees(earned), "spent" to rupees(spent), "saved" to rupees(earned - spent), "savings_rate_percent" to if (earned > 0) Math.round((earned - spent) / earned * 1000) / 10.0 else null,
      "months" to months, "whole_months_only" to true,
      "rows" to JSONArray(rows.map { obj("name" to it.label, "earned" to rupees(it.income), "total" to rupees(it.expense), "saved" to rupees(it.income - it.expense)) }),
    )
  }

  private suspend fun listEntries(a: JSONObject): JSONObject {
    val s = span(a)
    val w = where(a, s)
    val n = limit(a, 20, 50)
    val order = if (a.optString("sort") == "biggest") "t.amount DESC" else "t.date DESC"
    val rows = db.all("SELECT t.date, t.merchant, t.amount, t.note, t.source, c.name AS category, a.name AS account $from WHERE ${w.sql} ORDER BY $order LIMIT ?", w.params + n)
    val sum = db.first("SELECT COALESCE(SUM(t.amount), 0) AS total, COUNT(*) AS n $from WHERE ${w.sql}", w.params)
    return obj(
      "period" to dateSpan(s.from, s.to - 1), "total" to rupees(sum?.dbl("total") ?: 0.0), "payments" to sum?.int("n"), "_type" to a.optString("type"),
      "rows" to JSONArray(
        rows.map {
          obj(
            "date" to ymd(it.long("date") ?: 0), "name" to (mask(it.str("merchant")) ?: it.str("category") ?: "No name"), "total" to rupees(it.dbl("amount") ?: 0.0),
            "category" to it.str("category"), "account" to mask(it.str("account")),
            // An imported entry's note is the bank SMS itself: never sent.
            "note" to if (notes && it.str("source") == "manual") mask(it.str("note"))?.take(200) else null,
          )
        },
      ),
    )
  }

  private suspend fun accounts(): JSONObject {
    val balances = accountBalances(db)
    val nw = netWorth(db)
    val cards = cardStatements(db, now)
    return obj(
      "net_worth" to rupees(nw.net), "bank_cash_wallets" to rupees(nw.bank), "investments" to rupees(nw.investments), "card_dues" to rupees(nw.creditCardDue), "loans" to rupees(nw.loans),
      "rows" to JSONArray(
        listAccounts(db).map { a ->
          val card = cards.find { it.id == a.id }
          obj(
            "name" to mask(a.name), "type" to a.type, "total" to rupees(balances[a.id] ?: 0.0), "owed" to isLiability(a.type).takeIf { it }, "limit" to a.creditLimit?.let(::rupees),
            "interest_percent" to a.interestRate, "emi" to a.emi?.let(::rupees), "due_day" to a.dueDay, "this_cycle" to card?.open?.let { rupees(it.total) }, "last_statement" to card?.last?.let { rupees(it.total) },
          )
        },
      ),
    )
  }

  private suspend fun budgets(a: JSONObject): JSONObject {
    val first = parseDate(a.optString("month") + "-01") ?: throw ToolError("month must look like 2026-10")
    val (start, end) = monthRange(0, first)
    val b = budgetOverview(db, start, end, now)
    val rows = listOfNotNull(b.overall?.let { "All spending" to it.status }) + b.categories.map { (it.category?.name ?: "?") to it.status }
    return obj(
      "month" to monthLabel(start), "spent" to rupees(b.spent),
      "rows" to JSONArray(rows.map { (n, s) -> obj("name" to n, "total" to rupees(s.spent), "limit" to rupees(s.limit), "left" to rupees(s.remaining), "over" to rupees(s.over), "state" to s.state, "projected_over" to rupees(s.projectedOver)) }),
    )
  }

  private suspend fun bills(): JSONObject {
    val dues = collectDues(db, now).sortedBy { it.date }.take(30)
    val rec = visibleRecurring(db, now)
    return obj(
      "recurring_per_month" to rupees(rec.sumOf { it.monthly }),
      "due" to JSONArray(dues.map { obj("name" to mask(it.label), "date" to ymd(it.date), "total" to it.amount?.let(::rupees), "kind" to it.verb) }),
      "rows" to JSONArray(rec.sortedByDescending { it.monthly }.map { obj("name" to mask(it.merchant), "every" to it.cadence, "total" to rupees(it.amount), "per_month" to rupees(it.monthly), "next" to ymd(it.next), "went_up_by" to it.rise?.let(::rupees), "_color" to it.color, "_icon" to it.icon) }),
    )
  }

  private suspend fun investments(): JSONObject {
    val list = listInvestments(db)
    val rows = list.sortedByDescending { it.currentValue }.map { i ->
      val d = parseDetails(i)
      val entries = listInvestmentEntries(db, i.id)
      val xirr = if (i.type == "chit" || !hasKnownValue(i.type, entries)) null else returnOf(entries, i.currentValue, now)
      obj(
        "name" to mask(i.name), "type" to (INVESTMENT_TYPE_LABELS[i.type] ?: i.type), "put_in" to rupees(i.investedAmount), "total" to rupees(i.currentValue),
        "gain" to if (i.type == "chit") null else rupees(i.currentValue - i.investedAmount), "yearly_return_percent" to xirr?.takeIf { it.isFinite() }?.let { Math.round(it * 1000) / 10.0 },
        "interest_percent" to i.interestRate, "matures" to i.maturityDate?.takeIf { it > 0 }?.let(::ymd), "paid_out_so_far" to entries.filter { it.kind == "dividend" || it.kind == "interest" }.sumOf { it.amount }.takeIf { it > 0 }?.let(::rupees), "pays_at_maturity" to d.maturityAmount?.let(::rupees),
        "pays_you" to d.income?.amount?.let(::rupees), "pays_you_next" to d.income?.let { nextDue(it, now) }?.let(::ymd),
        "regular_payment" to d.schedule?.amount?.let(::rupees), "next_payment" to d.schedule?.let { nextDue(it, now) }?.let(::ymd), "last_payment" to d.schedule?.last?.let(::ymd),
        "details" to d.info.takeIf { it.isNotEmpty() }?.joinToString("; ") { "${it.first}: ${mask(it.second)}" },
      )
    }
    return obj("total" to rupees(list.sumOf { it.currentValue }), "put_in" to rupees(list.sumOf { it.investedAmount }), "rows" to JSONArray(rows))
  }

  private suspend fun goals(): JSONObject {
    val balances = accountBalances(db)
    val rows = db.all("SELECT * FROM goals WHERE deleted = 0").map(::goalOf).map { g ->
      val p = goalProgress(g.target, if (g.accountId != null) balances[g.accountId] ?: 0.0 else g.saved, g.targetDate, now)
      obj("name" to mask(g.name), "total" to rupees(p.saved), "target" to rupees(g.target), "left" to rupees(p.left), "by" to g.targetDate?.let(::ymd), "needed_per_month" to p.perMonth?.let(::rupees), "late" to p.late.takeIf { it })
    }
    return obj("rows" to JSONArray(rows))
  }

  // ---- Report ----

  /** "r2.rows.0.total" → the value in that result. */
  private fun resolve(ref: String): Any? {
    val path = ref.trim().replace("[", ".").replace("]", "").split('.').filter { it.isNotEmpty() }
    var at: Any? = results[path.firstOrNull() ?: return null]
    for (k in path.drop(1)) at = when (val v = at) {
      is JSONObject -> v.opt(k)
      is JSONArray -> k.toIntOrNull()?.let { v.opt(it) }
      else -> null
    }
    return at
  }

  private fun makeReport(a: JSONObject): String {
    if (results.isEmpty()) throw ToolError("Look up the data first")
    val figures = a.optJSONArray("figures").mapObjects { f ->
      val ref = f.text("ref")
      val label = f.optString("label")
      val unit = f.text("unit") ?: "money"
      if (ref != null) Figure(label, (resolve(ref) as? Number)?.toDouble() ?: throw ToolError("No number at \"$ref\" for \"$label\". Results: ${results.keys.joinToString(", ")}"), unit)
      else Figure(label, f.optDouble("value").takeIf { it.isFinite() } ?: throw ToolError("\"$label\" needs a ref or a value"), unit, estimate = true)
    }
    val charts = a.optJSONArray("charts").mapObjects { c ->
      val ref = c.optString("ref")
      val type = c.optString("type")
      val rows = resolve(ref) as? JSONArray ?: throw ToolError("No rows at \"$ref\" for the chart \"${c.optString("title")}\"")
      val field = c.text("value") ?: "total"
      val points = rows.mapObjects { r ->
        ReportPoint(r.text("name") ?: r.text("date") ?: "", (r.opt(field) as? Number)?.toDouble() ?: throw ToolError("Rows at \"$ref\" have no number \"$field\""), if (type == "flow") (r.opt("earned") as? Number)?.toDouble() ?: throw ToolError("A flow chart needs money_in_out rows") else null, r.text("_color"), r.text("_icon"))
      }
      ReportChart(c.optString("title"), type.takeIf { it == "shares" || it == "flow" } ?: "bars", points)
    }.filter { it.points.isNotEmpty() }
    val title = a.text("title") ?: throw ToolError("The report needs a title")
    report = Report(UUID.randomUUID().toString(), title, a.optString("period"), System.currentTimeMillis(), figures.take(8), charts.take(4), a.optJSONArray("findings").strings().take(6), a.optJSONArray("suggestions").strings().take(5))
    return obj("shown" to true, "note" to "The user sees the report. Reply with one short sentence, the main point: the report has the rest.").toString()
  }
}

/** What the screen says while a lookup runs. */
fun stepLabel(name: String, a: JSONObject): String {
  val what = a.text("merchant") ?: a.text("category") ?: a.text("tag") ?: if (a.optString("type") == "income") "income" else "spending"
  val s = parseDate(a.optString("from")); val e = parseDate(a.optString("to"))
  val span = if (s != null && e != null && e >= s) ", ${dateSpan(s, e)}" else ""
  return when (name) {
    "query_money" -> "Checking $what$span…"
    "compare_periods" -> "Comparing $what$span…"
    "money_in_out" -> "Checking money in and out$span…"
    "list_transactions" -> "Looking through entries$span…"
    "accounts_and_net_worth" -> "Checking balances…"
    "budgets" -> "Checking budgets…"
    "bills_and_subscriptions" -> "Checking bills…"
    "investments" -> "Checking investments…"
    "goals" -> "Checking goals…"
    in PREPARES -> "Preparing it for you…"
    "make_report" -> "Making your report…"
    else -> "Thinking…"
  }
}
