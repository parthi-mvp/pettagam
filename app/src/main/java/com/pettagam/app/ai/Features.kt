package com.pettagam.app.ai

import com.pettagam.app.budget.budgetOverview
import com.pettagam.app.db.Db
import com.pettagam.app.db.INVESTMENT_TYPE_LABELS
import com.pettagam.app.db.Investment
import com.pettagam.app.db.InvestmentEntry
import com.pettagam.app.db.accountBalances
import com.pettagam.app.db.dbl
import com.pettagam.app.db.listAccounts
import com.pettagam.app.db.listInvestments
import com.pettagam.app.db.str
import com.pettagam.app.lib.CashEntry
import com.pettagam.app.lib.chitPlan
import com.pettagam.app.lib.chitSummary
import com.pettagam.app.lib.cleanTag
import com.pettagam.app.lib.fdAccruedValue
import com.pettagam.app.lib.monthLabel
import com.pettagam.app.lib.monthRange
import com.pettagam.app.lib.parseDetails
import com.pettagam.app.reports.categoryBreakdown
import com.pettagam.app.reports.insights
import com.pettagam.app.reports.monthlyTrend
import com.pettagam.app.reports.netWorth
import com.pettagam.app.reports.topMerchants
import com.pettagam.app.sms.jsRegex
import com.pettagam.app.sms.redactSms
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** kind: "expense" | "income" */
data class Cat(val name: String, val kind: String)

private const val CHUNK = 25
// shortcut: caps one scan at 100 messages to bound cost/latency; raise or paginate if users import bigger backlogs.
private const val MAX = 100

/** A JSON object whose null values stay (JSON.stringify keeps null); leave a key out for `undefined`. */
private fun obj(vararg p: Pair<String, Any?>) = JSONObject().apply { for ((k, v) in p) put(k, v ?: JSONObject.NULL) }

private fun catLines(cats: List<Cat>) =
  "Expense categories: ${cats.filter { it.kind == "expense" }.joinToString(", ") { it.name }}\n" +
    "Income categories: ${cats.filter { it.kind == "income" }.joinToString(", ") { it.name }}"

/** Read bank/card/UPI SMS the rule parser couldn't, and categorise ones it could. Indexes refer to `bodies`. */
suspend fun aiReadSms(bodies: List<String>, cats: List<Cat>): List<AiSmsItem> {
  val system =
    "You read Indian bank, credit card and UPI SMS alerts. For each message that records money actually debited or credited, " +
      "return {\"i\": its index, \"type\": \"expense\" or \"income\", \"amount\": rupees as a number, \"merchant\": payee or payer name or null, " +
      "\"category\": an exact name from the lists below or null}. Leave out OTPs, offers, reminders, bills due, and failed or pending payments.\n" +
      "${catLines(cats)}\nReply only with JSON: {\"items\": [...]}"
  val chunks = (0 until minOf(bodies.size, MAX) step CHUNK).toList()
  val results = coroutineScope {
    chunks.map { start ->
      async {
        try {
          val part = bodies.drop(start).take(CHUNK)
          val user = JSONArray(part.mapIndexed { i, b -> obj("i" to i, "sms" to redactSms(b)) }).toString()
          val reply = chat(listOf(Message("system", system), Message("user", user)), json = true)
          Result.success(readAiSms(reply, part.size, cats).map { it.copy(i = it.i + start) })
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          Result.failure<List<AiSmsItem>>(e)
        }
      }
    }.awaitAll()
  }
  val ok = results.flatMap { it.getOrNull() ?: emptyList() }
  // Every chunk failing is worth surfacing (bad key, offline); partial failures just fall back to the rules.
  val failed = results.firstOrNull { it.isFailure }
  if (ok.isEmpty() && failed != null) throw failed.exceptionOrNull()!!
  return ok
}

/**
 * Best category for a transaction, plus up to 3 of the user's tags that fit it. Tags come only from
 * `tags` (the user's own and the starter ones), so the AI can't invent labels. SMS text is redacted first.
 */
suspend fun aiSuggestCategoryAndTags(text: String, kind: String, names: List<String>, tags: List<String>): ReadAiSuggestion {
  val reply = chat(
    listOf(
      Message(
        "system",
        "Classify an Indian personal-finance $kind. Pick the single best category from: ${names.joinToString(", ")}. " +
          "Then pick tags from this list only: ${tags.joinToString(", ").ifEmpty { "(none)" }}. Tags mark a purpose or an event that cuts across " +
          "categories (a trip, office expenses to claim back, tax saving, shared bills); pick one only when the text clearly " +
          "supports it, and never just because it was used recently. If none of them fits, propose one new_tag when the merchant " +
          "suggests a purpose worth tracking across categories (e.g. \"Work tools\" for software or AI subscriptions like Claude, " +
          "GitHub or Figma; \"Goa trip\" for a travel booking; \"Home setup\" for furniture): 1-3 words, Title Case, not a category " +
          "name. Use null only when nothing sensible fits. " +
          "Reply only with JSON: {\"category\": exact name from the category list or null, \"tags\": [exact names from the tag list], \"new_tag\": string or null}",
      ),
      Message("user", redactSms(text)),
    ),
    json = true,
  )
  return readAiSuggestion(reply, names, tags)
}

/**
 * The user is typing a tag: up to 3 tags that fit both what they typed and this entry. Existing tags
 * come back in their own spelling; new ones are short and cleaned. The entry text is redacted first.
 */
suspend fun aiCompleteTag(typed: String, entryText: String, tags: List<String>): List<String> {
  val reply = chat(
    listOf(
      Message(
        "system",
        "Tags label Indian personal-finance entries by purpose or event across categories (a trip, office claims, a wedding). " +
          "The user is typing a tag for the entry below. Their existing tags: ${tags.joinToString(", ").ifEmpty { "(none)" }}. " +
          "Suggest up to 3 tags related to what they typed that fit this entry: an existing one when it fits (exact spelling), " +
          "else a new one of 1-3 words in Title Case. Reply only with JSON: {\"tags\": [..]}",
      ),
      Message("user", "Typed: $typed\nEntry: ${redactSms(entryText).ifEmpty { "(no details)" }}"),
    ),
    json = true,
  )
  val raw = ((readJson(reply) as? JSONObject)?.opt("tags") as? JSONArray)?.let { a -> (0 until a.length()).map { a.opt(it) } } ?: emptyList()
  val out = mutableListOf<String>()
  for (t in raw) {
    val name = if (t is String) matchName(t, tags) ?: cleanTag(t) else null
    if (name != null && out.none { it.lowercase() == name.lowercase() }) out += name
  }
  return out.take(3)
}

private fun rupees(n: Double) = Math.round(n)
private fun ymd(ms: Long) = SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH).format(Date(ms))

/** Tone + language for prose answers; read per call so a settings change applies immediately. */
internal fun style() =
  (if (useAi.getState().lang == "ta") "Write in simple, everyday Tamil (தமிழ்) script for an Indian user; keep merchant and bank names as they are. "
  else "Write in plain, friendly English for an Indian user. ") +
    "Amounts in ₹ with Indian digit grouping. Be specific with numbers from the data; never invent figures. No headings, no markdown, no disclaimers."

private fun draftPrompt(accounts: List<String>, cats: List<Cat>): String {
  val now = System.currentTimeMillis()
  return "Turn the user's money transaction into JSON. Today is ${SimpleDateFormat("EEEE", Locale.ENGLISH).format(Date(now))} ${ymd(now)}.\n" +
    "Accounts: ${accounts.joinToString(", ")}\n${catLines(cats)}\n" +
    "Reply only with JSON: {\"type\": \"expense\"|\"income\"|\"transfer\", \"amount\": number, \"account\": exact account name or null, " +
    "\"to_account\": exact account name for transfers or null, \"category\": exact category name or null, \"merchant\": payee/payer or null, " +
    "\"note\": anything else worth keeping or null, \"date\": \"YYYY-MM-DD\" or null}. A credit card bill payment is a transfer to the card."
}

/** "paid 450 swiggy yesterday from HDFC" → form fields. */
suspend fun aiDraftTransaction(text: String, accounts: List<String>, cats: List<Cat>): AiDraft {
  val reply = chat(listOf(Message("system", draftPrompt(accounts, cats)), Message("user", text)), json = true)
  return readAiDraft(reply, accounts, cats)
}

/** Photo of a bill or receipt (base64 JPEG) → form fields. Needs a model that accepts images. */
suspend fun aiDraftFromImage(base64: String, accounts: List<String>, cats: List<Cat>): AiDraft {
  val reply = chat(
    listOf(
      Message("system", draftPrompt(accounts, cats) + " The user sent a photo of a bill or receipt: use the final total paid, the shop name and the bill date."),
      Message("user", image = "data:image/jpeg;base64,$base64"),
    ),
    json = true,
  )
  return readAiDraft(reply, accounts, cats)
}

private suspend fun monthData(db: Db, offset: Int): JSONObject {
  val (start, end) = monthRange(offset)
  val spent = categoryBreakdown(db, start, end)
  val earned = categoryBreakdown(db, start, end, "income")
  val merchants = topMerchants(db, start, end, 8)
  val budget = budgetOverview(db, start, end)
  // Budgets so the assistant can answer "am I over on food?" (state: ok / near = 80%+ / over).
  fun asBudget(name: String, limit: Double, spentN: Double, state: String, projectedOver: Double) =
    obj("name" to name, "limit" to rupees(limit), "spent" to rupees(spentN), "state" to state)
      .apply { if (projectedOver > 0) put("projected_over_by_month_end", rupees(projectedOver)) }
  val budgets = JSONArray()
  budget.overall?.status?.let { budgets.put(asBudget("All spending", it.limit, it.spent, it.state, it.projectedOver)) }
  for (c in budget.categories) budgets.put(asBudget(c.category?.name ?: "?", c.status.limit, c.status.spent, c.status.state, c.status.projectedOver))
  return obj(
    "month" to monthLabel(start),
    "spent" to rupees(spent.sumOf { it.total }),
    "earned" to rupees(earned.sumOf { it.total }),
    "spending_by_category" to JSONArray(spent.map { obj("name" to it.name, "total" to rupees(it.total)) }),
    "income_by_category" to JSONArray(earned.map { obj("name" to it.name, "total" to rupees(it.total)) }),
    "top_merchants" to JSONArray(merchants.map { obj("merchant" to it.merchant, "total" to rupees(it.total), "payments" to it.count) }),
    "budgets" to budgets,
  )
}

/** Short written review of a month against the month before. */
suspend fun aiMonthSummary(db: Db, offset: Int): String {
  val cur = monthData(db, offset)
  val prev = monthData(db, offset - 1)
  val notes = if (offset == 0) insights(db) else emptyList()
  val partial = if (offset == 0) " ${cur.getString("month")} is still in progress (today is day ${Calendar.getInstance().get(Calendar.DAY_OF_MONTH)})." else ""
  return chat(
    listOf(
      Message(
        "system",
        "Summarise this person's month in 3 to 5 short sentences, each on its own line starting with \"• \". Cover how spending and income compare with the previous month, " +
          "the biggest changes by category or merchant, and one practical suggestion.$partial ${style()}",
      ),
      Message("user", obj("this_month" to cur, "previous_month" to prev, "app_notes" to JSONArray(notes)).toString()),
    ),
  )
}

/** Everything "Ask your money" may use: totals the app already computes, never raw transactions. */
suspend fun moneySnapshot(db: Db): JSONObject {
  val months = (0 until 12).map { monthData(db, -it) }
  val nw = netWorth(db)
  val accounts = listAccounts(db)
  val balances = accountBalances(db)
  return obj(
    "today" to ymd(System.currentTimeMillis()),
    "average_monthly_savings_last_6_full_months" to rupees(monthlyTrend(db, 7).take(6).sumOf { it.income - it.expense } / 6),
    "months" to JSONArray(months),
    "accounts" to JSONArray(accounts.map { obj("name" to it.name, "type" to it.type, "balance" to rupees(balances[it.id] ?: 0.0), "credit_limit" to it.creditLimit) }),
    "net_worth" to obj(
      "bank_cash_wallets" to rupees(nw.bank),
      "investments_value" to rupees(nw.investments),
      "invested" to rupees(nw.invested),
      "card_dues" to rupees(nw.creditCardDue),
      "loans" to rupees(nw.loans),
      "net" to rupees(nw.net),
      "investments_by_type" to JSONArray(nw.allocation.map { obj("type" to it.label, "value" to rupees(it.value), "invested" to rupees(it.invested), "count" to it.count) }),
    ),
  )
}

/** role: "user" | "assistant" */
data class Turn(val role: String, val content: String)

/** Answer a question from the snapshot; `history` ends with the user's question. */
suspend fun aiAsk(snapshot: JSONObject, history: List<Turn>): String = chat(
  listOf(
    Message(
      "system",
      "You answer questions about the user's own finances using only this data from their Pettagam app (monthly totals for the last 12 months, " +
        "account balances, net worth). For credit cards and loans, balance is the amount owed. For savings goals, work out the monthly amount needed " +
        "and compare it with average_monthly_savings_last_6_full_months. If the data cannot answer the question, say what is missing " +
        "instead of guessing. Keep answers under 120 words. ${style()}\nDATA: $snapshot",
    ),
  ) +
    // shortcut: keeps only the last 10 turns so the prompt stays small; summarise older turns if long chats matter.
    history.takeLast(10).map { Message(it.role, it.content) },
)

private fun chitFacts(inv: Investment, entries: List<InvestmentEntry>): Any {
  val plan = chitPlan(parseDetails(inv)) ?: return detailsJson(inv)
  val s = chitSummary(plan, entries.map { CashEntry(it.kind, it.amount, it.date, it.units) }, inv.startDate)
  return obj(
    "chit_value" to plan.value,
    "months" to plan.months,
    "subscription" to rupees(plan.sub),
    "installments_paid" to s.paidCount,
    "paid_so_far" to rupees(s.paid),
    "dividends_so_far" to rupees(s.dividendsSoFar),
    "prized" to s.prized,
    "prize_received" to rupees(if (s.received != 0.0) s.received else s.pendingPrize),
    "payout_at_end_if_not_prized" to rupees(s.finalPayout),
    "still_to_pay_estimate" to rupees(s.remainingDues),
    "projected_result_whole_chit" to rupees(s.result),
    "yearly_rate" to s.rate?.let { "${it.kind} ${String.format(Locale.US, "%.1f", it.pct)}%" },
  )
}

/** The stored details JSON as is ({} when missing or unreadable). */
private fun detailsJson(inv: Investment): Any = parseDetails(inv).copy().apply { info = info.map { it.first to mask(it.second)!! } }.json

/** Plain-language read on one investment: returns, maturity, what to watch. */
suspend fun aiExplainInvestment(inv: Investment, entries: List<InvestmentEntry>): String {
  fun date(ms: Long?) = if (ms != null && ms != 0L) ymd(ms) else null
  val rate = inv.interestRate?.takeIf { it != 0.0 }
  val start = inv.startDate?.takeIf { it != 0L }
  val maturity = inv.maturityDate?.takeIf { it != 0L }
  val data = obj(
    "today" to ymd(System.currentTimeMillis()),
  ).apply {
    putOpt("type", INVESTMENT_TYPE_LABELS[inv.type])
    put("name", inv.name)
    put("institution", inv.institution ?: JSONObject.NULL)
    put("invested", rupees(inv.investedAmount))
    put("current_value", rupees(inv.currentValue))
    put("quantity", inv.quantity ?: JSONObject.NULL)
    put("interest_rate_pct", inv.interestRate ?: JSONObject.NULL)
    put("start_date", date(inv.startDate) ?: JSONObject.NULL)
    put("maturity_date", date(inv.maturityDate) ?: JSONObject.NULL)
    if (inv.type == "fd" && rate != null && start != null) put("fd_value_today_quarterly_compounding", rupees(fdAccruedValue(inv.investedAmount, rate, start)))
    if (inv.type == "fd" && rate != null && start != null && maturity != null) {
      put("fd_value_at_maturity", rupees(fdAccruedValue(inv.investedAmount, rate, start, maturity, maturity)))
    }
    if (inv.type != "chit") put("details", detailsJson(inv))
    if (inv.type == "chit") put("chit", chitFacts(inv, entries))
    put("entries", JSONArray(entries.take(60).map { obj("date" to date(it.date), "kind" to it.kind, "amount" to rupees(it.amount), "units" to it.units) }))
  }
  return chat(
    listOf(
      Message(
        "system",
        "Explain this investment to its owner in 3 to 5 short sentences, each on its own line starting with \"• \": what it has returned so far " +
          "(absolute and rough annual %), what happens next (maturity, remaining chit installments, payouts), and one thing to keep an eye on. " +
          "Use the provided computed values rather than recalculating. ${style()}",
      ),
      Message("user", data.toString()),
    ),
  )
}

data class MerchantItem(val merchant: String, val type: String)

/** Pick a category for each merchant. Returns index → exact category name of the matching kind. */
suspend fun aiCategoriseMerchants(items: List<MerchantItem>, cats: List<Cat>): Map<Int, String> {
  val reply = chat(
    listOf(
      Message(
        "system",
        "For each Indian payment merchant or payee, pick the best category from the lists (expense list for expenses, income list for income). " +
          "Leave out ones you can't tell.\n${catLines(cats)}\nReply only with JSON: {\"items\": [{\"i\": index, \"value\": exact category name}]}",
      ),
      Message("user", JSONArray(items.mapIndexed { i, it -> obj("i" to i, "merchant" to it.merchant, "type" to it.type) }).toString()),
    ),
    json = true,
  )
  val out = linkedMapOf<Int, String>()
  for ((i, v) in readAiPicks(reply, items.size)) {
    val name = matchName(v, cats.filter { it.kind == items[i].type }.map { it.name })
    if (name != null) out[i] = name
  }
  return out
}

/** Tidy raw merchant strings ("UPI-SWIGGY8@ICICI" → "Swiggy"). Returns index → new name, only where it changes. */
suspend fun aiCleanMerchants(names: List<String>): Map<Int, String> {
  val reply = chat(
    listOf(
      Message(
        "system",
        "Clean up merchant names from Indian bank statements and UPI alerts into the short brand or person name a person would say " +
          "(e.g. \"UPI-SWIGGY8@ICICI\" → \"Swiggy\", \"AMAZON PAY INDIA PVT\" → \"Amazon\", \"IOCL PETROL BUNK 23\" → \"Indian Oil\"). " +
          "Use the same spelling for the same business. Leave out names that are already clean or that you are unsure about. " +
          "Reply only with JSON: {\"items\": [{\"i\": index, \"value\": clean name}]}",
      ),
      Message("user", JSONArray(names.mapIndexed { i, merchant -> obj("i" to i, "merchant" to merchant) }).toString()),
    ),
    json = true,
  )
  val out = linkedMapOf<Int, String>()
  for ((i, v) in readAiPicks(reply, names.size)) if (v != names[i]) out[i] = v
  return out
}

/** Plain-language advice on bidding for a chit now vs waiting, from numbers the app worked out. */
suspend fun aiChitAdvice(
  inv: Investment,
  month: Int,
  months: Int,
  discount: Double,
  prizeNow: Double,
  costPct: Double?,
  targetPct: Double,
  maxDiscount: Double?,
  waitReturnPct: Double?,
  finalPayout: Double,
  remainingDues: Double,
): String {
  val d = parseDetails(inv)
  fun pct(n: Double?) = n?.let { Math.round(it * 10) / 10.0 }
  return chat(
    listOf(
      Message(
        "system",
        "You help an Indian chit fund member decide whether to bid in this month's auction or wait. In 4 to 6 short lines, each starting with \"• \": " +
          "say what taking the prize at this discount effectively costs per year, the biggest discount that keeps the cost under their limit, " +
          "what waiting to the end earns per year, and compare with typical alternatives (personal loan ~11-16%, gold loan ~9-12%, FD ~6.5-7.5%). " +
          "Bidding makes sense only if they genuinely need the money or can earn more than the cost. All rates were computed by the app " +
          "(dividends, 18% GST on commission included); use them, do not recalculate. ${style()}",
      ),
      Message(
        "user",
        JSONObject().apply {
          putOpt("chit_value", d.chitValue)
          put("total_months", months)
          putOpt("monthly_subscription", d.installment)
          put("this_month", month)
          put("discount_bid", rupees(discount))
          put("prize_if_won", rupees(prizeNow))
          put("yearly_cost_of_taking_now_pct", pct(costPct) ?: JSONObject.NULL)
          put("max_cost_pct_user_accepts", targetPct)
          put("max_discount_within_that_cost", maxDiscount?.let { rupees(it) } ?: JSONObject.NULL)
          put("yearly_return_of_waiting_pct", pct(waitReturnPct) ?: JSONObject.NULL)
          put("payout_if_waiting_to_end", rupees(finalPayout))
          put("installments_still_to_pay_total", rupees(remainingDues))
        }.toString(),
      ),
    ),
  )
}

data class FinancialYear(val start: Long, val end: Long, val label: String)

/** Indian financial year (1 Apr to 31 Mar) containing `d`. */
fun financialYear(d: Long = System.currentTimeMillis()): FinancialYear {
  val c = Calendar.getInstance().apply { timeInMillis = d }
  val y = if (c.get(Calendar.MONTH) >= 3) c.get(Calendar.YEAR) else c.get(Calendar.YEAR) - 1
  fun at(year: Int) = Calendar.getInstance().apply { clear(); set(year, 3, 1) }.timeInMillis
  return FinancialYear(at(y), at(y + 1), "FY $y-${(y + 1).toString().substring(2)}")
}

private val TAX_SAVER = jsRegex("""elss|tax ?saver""", "i")

/** Section 80C / 80CCD(1B) check for the current financial year, from investment entries and education spends. */
suspend fun aiTaxCheck(db: Db): String {
  val fy = financialYear()
  val invs = listInvestments(db)
  val byId = db.all(
    """SELECT investment_id, SUM(amount) AS total FROM investment_entries
       WHERE deleted = 0 AND kind IN ('buy', 'contribution') AND date >= ? AND date < ? GROUP BY investment_id""",
    listOf(fy.start, fy.end),
  ).associate { it.str("investment_id") to (it.dbl("total") ?: 0.0) }
  val eligible = invs
    .filter { it.type == "ppf" || it.type == "epf" || it.type == "nps" || (it.type == "mutual_fund" && TAX_SAVER.containsMatchIn(it.name)) }
    .map { JSONObject().put("name", it.name).putOpt("type", if (it.type == "mutual_fund") "ELSS" else INVESTMENT_TYPE_LABELS[it.type]).put("paid_this_fy", rupees(byId[it.id] ?: 0.0)) }
  val education = categoryBreakdown(db, fy.start, fy.end)
  val fees = rupees(education.find { it.name == "Education" }?.total ?: 0.0)
  return chat(
    listOf(
      Message(
        "system",
        "You give a short Indian income-tax saving check for the current financial year, in 4 to 6 lines each starting with \"• \". " +
          "Section 80C limit is ₹1,50,000 (PPF, EPF employee share, ELSS, children's tuition fees, life insurance, home-loan principal). " +
          "NPS gets an extra ₹50,000 under 80CCD(1B). These deductions apply only under the old tax regime; say so once. " +
          "Show how much of 80C looks used and how much room is left, mention the \"Education\" spend only as possible tuition fees, " +
          "and name items the app can't see (insurance premiums, home-loan principal). Use the given totals; do not invent amounts. " +
          style(),
      ),
      Message(
        "user",
        obj(
          "financial_year" to fy.label,
          "today" to ymd(System.currentTimeMillis()),
          "eligible_investments" to JSONArray(eligible),
          "education_spend_this_fy" to fees,
          "note" to "EPF entries may include employer share; only the employee share counts.",
        ).toString(),
      ),
    ),
  )
}
