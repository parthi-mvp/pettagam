package com.pettagam.app.components

import com.pettagam.app.ui.RadiusCard
import com.pettagam.app.lib.money
import com.pettagam.app.db.isLiability
import com.pettagam.app.db.accountBalances
import com.pettagam.app.ui.glow
import com.pettagam.app.ui.PickRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pettagam.app.budget.BudgetStatus
import com.pettagam.app.catalog.BANKS
import com.pettagam.app.catalog.BANK_KIND_LABEL
import com.pettagam.app.catalog.Bank
import com.pettagam.app.catalog.matchBank
import com.pettagam.app.db.ACCOUNT_TYPE_LABELS
import com.pettagam.app.db.ACCOUNT_TYPE_ORDER
import com.pettagam.app.db.Account
import com.pettagam.app.db.INVESTMENT_TYPE_LABELS
import com.pettagam.app.db.int
import com.pettagam.app.db.str
import com.pettagam.app.db.useLiveQuery
import com.pettagam.app.lib.haptic
import com.pettagam.app.theme.hex
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.IconTile
import com.pettagam.app.ui.OptionRow
import com.pettagam.app.ui.SearchBox
import com.pettagam.app.ui.Sheet
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.TileGrid
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.fieldSurface
import com.pettagam.app.ui.pressable
import com.pettagam.app.ui.rememberSheetRef
import kotlin.math.roundToInt

/** A choice in a category chooser. `color` is the category's "#hex"; `icon` its stored icon. */
data class Option(val value: String, val label: String, val color: String? = null, val icon: String? = null)

/** Dashed outline (RN border-dashed), drawn inside the bounds. */
internal fun Modifier.dashedBorder(color: Color, radius: Dp, width: Dp = 1.dp) = drawBehind {
  val w = width.toPx()
  drawRoundRect(
    color, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(radius.toPx()),
    Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3 * w, 3 * w))),
  )
}

/** The closed state both pickers share: a field-shaped row with an icon tile, the current pick and a chevron. `leading` replaces the tile (a bank logo). */
@Composable
private fun PickerRow(label: String, text: String, icon: String, set: Boolean, onPress: () -> Unit, leading: (@Composable () -> Unit)? = null) {
  val c = theme
  Row(
    Modifier.fillMaxWidth().pressable(0.99f, label = "$label: ${if (set) text else "not set"}", onPress = onPress).fieldSurface(12).height(40.dp).padding(start = 6.dp, end = 12.dp),
    Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
  ) {
    if (leading != null) leading()
    else Box(Modifier.size(28.dp).background(c.primarySoft, RoundedCornerShape(8.dp)), Alignment.Center) { Icon(icon, 16, if (set) c.primary else c.fgSubtle) }
    Text(text, Modifier.weight(1f), tone = if (set) Tone.Default else Tone.Subtle, maxLines = 1)
    Icon("chevronDown", 18, c.fgMuted)
  }
}

private val ACCOUNT_ORDER = ACCOUNT_TYPE_ORDER

val ACCOUNT_ICON: Map<String, String> = mapOf(
  "bank" to "ms:account_balance", "overdraft" to "ms:money_off", "credit_card" to "ms:payment", "pay_later" to "ms:event_upcoming",
  "wallet" to "ms:account_balance_wallet", "meal_card" to "ms:restaurant", "fastag" to "ms:local_taxi", "cash" to "ms:payments",
  "loan" to "ms:request_quote", "lent" to "ms:call_made", "borrowed" to "ms:call_received",
)

/** Each account kind's tint, by family (banks blue, cards violet, wallets teal, cash green, loans and people red). */
val ACCOUNT_TYPE_COLOR: Map<String, String> = mapOf(
  "bank" to "#1D6FE0", "overdraft" to "#1D6FE0", "credit_card" to "#7A5AF8", "pay_later" to "#7A5AF8",
  "wallet" to "#0E9AA7", "meal_card" to "#0E9AA7", "fastag" to "#0E9AA7", "cash" to "#12A150",
  "loan" to "#E4572E", "lent" to "#E4572E", "borrowed" to "#E4572E",
)

private class AccountGroup(val title: String, val accounts: List<Account>)

/** Account chooser: same closed row; the sheet lists accounts grouped by type with bank · ••last4 under each. */
@Composable
fun AccountPicker(label: String, accounts: List<Account>, value: String?, onChange: (String) -> Unit, row: Boolean = false) {
  val sheet = rememberSheetRef()
  val usage = useUsage("account_id")
  var query by remember { mutableStateOf("") }
  val q = query.trim().lowercase()
  val current = accounts.find { it.id == value }

  // Searching: one flat list. Otherwise your most-used accounts on top, then the rest by type.
  val top = if (q.isNotEmpty() || accounts.size <= SEARCH_FROM_ACCOUNTS) emptyList() else mostUsed(accounts, { it.id }, usage, 3)
  val rest = accounts.filter { it !in top && accountHit(it, q) }
  val groups = (if (top.isNotEmpty()) listOf(AccountGroup("Most used", top)) else emptyList()) +
    ACCOUNT_ORDER.map { t -> AccountGroup(ACCOUNT_TYPE_LABELS[t] ?: t, rest.filter { it.type == t }) }.filter { it.accounts.isNotEmpty() }

  val pick = { v: String ->
    if (v != value) haptic.selection()
    onChange(v)
    query = ""
    sheet.dismiss()
  }

  // `row`: a row of a FormPanel (label left, the account right) instead of a labelled box.
  if (row) PickRow(label, current?.name, { sheet.present() }, "Choose an account") {
    BankLogo(institution = current?.institution, fallback = ACCOUNT_ICON[current?.type] ?: "bank", size = 26)
  }
  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
    if (!row) Text(label, variant = Variant.Small)
    if (!row) PickerRow(
      label, if (current != null) current.name + (if (!current.last4.isNullOrEmpty()) " ••${current.last4}" else "") else "Choose an account",
      if (current != null) ACCOUNT_ICON[current.type] ?: "bank" else "bank", current != null, { sheet.present() },
      if (current != null) ({ BankLogo(institution = current.institution, fallback = ACCOUNT_ICON[current.type] ?: "bank", size = 28) }) else null,
    )
    Sheet(sheet, title = label, scrollable = true, height = 0.7f) {
      val balances = useLiveQuery(listOf("accounts", "transactions")) { accountBalances(it) }.data ?: emptyMap()
      fun worth(a: Account) = balances[a.id]?.let { b -> if (isLiability(a.type)) "${money(b)} owed" else money(b) }
      if (accounts.size > SEARCH_FROM_ACCOUNTS) SearchBox(query, { query = it }, "Search accounts")
      for (g in groups) Column(Modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.spacedBy(6.dp)) {
        Text(g.title, Modifier.padding(horizontal = 4.dp), Variant.Eyebrow)
        // Lit cards, two to a row: the ones you use most, or every account when there are only a few.
        if ((g === groups.first() && top.isNotEmpty()) || accounts.size <= SEARCH_FROM_ACCOUNTS) for (row in g.accounts.chunked(2)) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
          for (a in row) AccountCardTile(a, worth(a), a.id == value, Modifier.weight(1f)) { pick(a.id) }
          if (row.size == 1) Spacer(Modifier.weight(1f))
        }
        else for (a in g.accounts) OptionRow(
          a.name, { pick(a.id) }, subtitle = listOf(a.institution, if (!a.last4.isNullOrEmpty()) "••${a.last4}" else null).filter { !it.isNullOrEmpty() }.joinToString(" · "),
          active = a.id == value,
          trailing = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
              worth(a)?.let { Text(it, variant = Variant.Small, weight = 600, tone = Tone.Default, tabular = true, maxLines = 1) }
              if (a.id == value) Icon("check", 18, theme.primary, 2.2f)
            }
          },
        ) { BankLogo(institution = a.institution, fallback = ACCOUNT_ICON[a.type] ?: "bank") }
      }
      if (groups.isEmpty()) NoMatch("account", query)
    }
  }
}

/** An account as a lit card: its type's colour, logo, name and ••last4, and what's in it. */
@Composable
private fun AccountCardTile(a: Account, worth: String?, on: Boolean, modifier: Modifier, onPress: () -> Unit) {
  val tint = ACCOUNT_TYPE_COLOR[a.type]?.let { hex(it) } ?: theme.primary
  Column(
    modifier.pressable(0.97f, label = a.name, selected = on, onPress = onPress).glow(tint)
      .let { if (on) it.border(1.5.dp, tint, RadiusCard) else it }.height(112.dp).padding(12.dp),
    Arrangement.SpaceBetween,
  ) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Top) {
      BankLogo(institution = a.institution, fallback = ACCOUNT_ICON[a.type] ?: "bank", size = 34)
      if (on) Icon("check", 18, tint, 2.2f)
      else if (!a.last4.isNullOrEmpty()) Text("••${a.last4}", variant = Variant.Caption, tabular = true)
    }
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
      Text(a.name, weight = 600, maxLines = 1)
      if (worth != null) Text(worth, variant = Variant.Small, tabular = true, maxLines = 1)
    }
  }
}

/** How often each category / account is used in live transactions: choosers put your habits first. column: "category_id" | "account_id". */
@Composable
fun useUsage(column: String): Map<String, Int> {
  val q = useLiveQuery(listOf("transactions"), column) { db ->
    db.all("SELECT $column AS id, COUNT(*) AS n FROM transactions WHERE deleted = 0 AND $column IS NOT NULL GROUP BY $column").associate { it.str("id")!! to (it.int("n") ?: 0) }
  }
  return q.data ?: emptyMap()
}

/** The `n` most-used items (used at least once), busiest first. */
private fun <T> mostUsed(items: List<T>, id: (T) -> String, usage: Map<String, Int>, n: Int) =
  items.filter { (usage[id(it)] ?: 0) > 0 }.sortedByDescending { usage[id(it)] ?: 0 }.take(n)

/** Search and sections only pay off past a screenful; short lists show everything at once. */
private const val SEARCH_FROM = 8
private const val SEARCH_FROM_ACCOUNTS = 6
private const val TOP_CATEGORIES = 4

private fun accountHit(a: Account, q: String) =
  q.isEmpty() || listOf(a.name, a.institution, a.last4, a.cardLast4, ACCOUNT_TYPE_LABELS[a.type]).any { it?.lowercase()?.contains(q) == true }

@Composable
private fun NoMatch(what: String, query: String) =
  Text("No $what matches “${query.trim()}”", Modifier.fillMaxWidth().padding(vertical = 8.dp), Variant.Small, align = TextAlign.Center)

/** A small labelled block of tiles inside a chooser ("Most used", "All categories"). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TileSection(title: String?, content: @Composable () -> Unit) {
  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
    if (title != null) Text(title, Modifier.padding(horizontal = 2.dp), Variant.Caption, weight = 500)
    TileGrid(0.23f, content = content)
  }
}

/** One category: icon and name in a compact tile, four to a row. Picked = tinted in the category's colour. */
@Composable
fun CategoryTile(option: Option, active: Boolean, budget: BudgetStatus? = null, modifier: Modifier = Modifier, onPress: () -> Unit) {
  val color = option.color?.let { hex(it) } ?: theme.primary
  val shape = RoundedCornerShape(12.dp)
  val label = if (budget != null) "${option.label}, ${if (budget.state == "over") "over budget" else "${(budget.used * 100).roundToInt()}% of budget used"}" else option.label
  Column(
    modifier.fillMaxWidth(0.23f).pressable(0.95f, label = label, role = Role.RadioButton, selected = active, onPress = onPress)
      // Each lit faintly in its colour; the picked one filled with it and edged.
      .glow(color, shape = shape).let { if (active) it.background(color.copy(alpha = 0.14f), shape).border(1.5.dp, color, shape) else it }
      .padding(horizontal = 4.dp, vertical = 8.dp),
    Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally,
  ) {
    IconTile(categoryIcon(option.label, null, option.icon), color = option.color?.let { hex(it) }, size = 30)
    // A single long word ("Subscriptions") shrinks to fit; on two lines it would break in the middle.
    val word = ' ' !in option.label
    Text(option.label, Modifier.fillMaxWidth(), Variant.Caption, align = TextAlign.Center, tone = Tone.Default, weight = if (active) 500 else 400, maxLines = if (word) 1 else 2, fit = word)
    if (budget != null) BudgetBar(budget.used, budget.state, thin = true, modifier = Modifier.fillMaxWidth(0.6f))
  }
}

/**
 * Category chooser: search, then your most-used categories, then all the others, as compact tiles.
 * Short lists (income) skip search and sections. `budgetOf` adds this month's budget line to a tile.
 * `createKind` enables "+ New" and "+ Add “…”": they open the new-category sheet for this kind.
 * `onCreated`: after a category was created (and picked), e.g. to reload a list that isn't live.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CategoryGrid(
  options: List<Option>, value: String?, onPick: (String) -> Unit, budgetOf: ((String) -> BudgetStatus?)? = null, createKind: String? = null,
  onCreated: ((String) -> Unit)? = null,
) {
  val createSheet = rememberCategoryCreateRef()
  val primary = theme.primary
  val usage = useUsage("category_id")
  var query by remember { mutableStateOf("") }
  val q = query.trim().lowercase()
  val long = options.size > SEARCH_FROM
  val top = if (q.isNotEmpty() || !long) emptyList() else mostUsed(options, { it.value }, usage, TOP_CATEGORIES)
  val rest = options.filter { it !in top && (q.isEmpty() || it.label.lowercase().contains(q)) }
  // Tiles in a row share its height, like RN's flex-wrap stretch (a two-line name doesn't leave its neighbours short).
  @Composable
  fun tile(o: Option) = CategoryTile(o, o.value == value, budgetOf?.invoke(o.value)) { onPick(o.value) }
  // Names are unique ignoring case: "food & dining" finds Food & Dining instead of offering a copy.
  val typed = query.trim().replace(Regex("\\s+"), " ")
  val canCreate = createKind != null && typed.length >= 2 && options.none { it.label.lowercase() == typed.lowercase() }
  val create = { name: String -> if (createKind != null) createSheet.open(name, createKind) }
  val created: (String) -> Unit = { id ->
    query = ""
    onPick(id)
    onCreated?.invoke(id)
  }
  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
    if (long || createKind != null) SearchBox(query, { query = it }, if (createKind != null) "Search or add a category" else "Search categories")
    if (top.isNotEmpty()) TileSection("Most used") { top.forEach { tile(it) } }
    if (rest.isNotEmpty() || (createKind != null && q.isEmpty())) TileSection(if (top.isNotEmpty()) "All categories" else null) {
      rest.forEach { tile(it) }
      // Says adding is possible before anyone types: opens the new-category sheet.
      if (createKind != null && q.isEmpty()) Column(
        Modifier.fillMaxWidth(0.23f).pressable(0.95f, label = "New category") { create("") }.dashedBorder(theme.lineStrong, 12.dp, 1.5.dp)
          .padding(horizontal = 4.dp, vertical = 8.dp),
        Arrangement.spacedBy(4.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
      ) {
        Box(Modifier.size(30.dp), Alignment.Center) { Icon("plus", 18, primary, 2.4f) }
        Text("New", variant = Variant.Caption, align = TextAlign.Center, tone = Tone.Primary, weight = 500)
      }
    }
    if (q.isNotEmpty() && rest.isEmpty() && !canCreate) NoMatch("category", query)
    if (canCreate) Row(
      Modifier.fillMaxWidth().pressable(0.98f, label = "Add $typed as a new category") { create(typed) }.dashedBorder(theme.lineStrong, 12.dp).height(44.dp).padding(horizontal = 12.dp),
      Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
      Icon("plus", 16, primary, 2.4f)
      Text("Add “$typed” as a category", Modifier.weight(1f), weight = 500, tone = Tone.Primary, maxLines = 1)
    }
    if (createKind != null) CategoryCreateSheet(createSheet, onCreated = created)
  }
}

@Composable
fun CategoryPicker(label: String = "Category", options: List<Option>, value: String?, onChange: (String) -> Unit, createKind: String? = null) {
  val sheet = rememberSheetRef()
  val current = options.find { it.value == value }
  val pick = { v: String ->
    if (v != value) haptic.selection()
    onChange(v)
    sheet.dismiss()
  }
  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
    Text(label, variant = Variant.Small)
    PickerRow(label, current?.label ?: "Choose a category", if (current != null) categoryIcon(current.label, null, current.icon) else "list", current != null, { sheet.present() })
    Sheet(sheet, title = label, scrollable = true) {
      Box(Modifier.fillMaxWidth().padding(bottom = 16.dp)) { CategoryGrid(options, value, pick, createKind = createKind) }
    }
  }
}

data class PickerOption(val value: String, val label: String, val icon: String, val description: String? = null)

/** One-of-many chooser for a fixed list (account type, investment type): closed row, sheet with icon rows. */
@Composable
fun OptionPicker(label: String, options: List<PickerOption>, value: String, onChange: (String) -> Unit) {
  val sheet = rememberSheetRef()
  val ink = theme.primaryFg
  val current = options.find { it.value == value }
  val pick = { v: String ->
    if (v != value) haptic.selection()
    onChange(v)
    sheet.dismiss()
  }
  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
    Text(label, variant = Variant.Small)
    PickerRow(label, current?.label ?: "Choose", current?.icon ?: "list", current != null, { sheet.present() })
    Sheet(sheet, title = label, scrollable = options.size > 6) {
      Column(Modifier.fillMaxWidth().padding(bottom = 16.dp), Arrangement.spacedBy(6.dp)) {
        for (o in options) {
          val active = o.value == value
          OptionRow(o.label, { pick(o.value) }, subtitle = o.description, active = active, trailing = if (active) ({ Icon("check", 18, ink, 2.2f) }) else null) { IconTile(o.icon) }
        }
      }
    }
  }
}

private val ACCOUNT_HINT = mapOf(
  "bank" to "Savings, salary or current account",
  "overdraft" to "OD or loan against FD; can go below zero",
  "credit_card" to "Spend now, pay by the due date",
  "pay_later" to "Simpl, LazyPay, Amazon or Flipkart Pay Later",
  "wallet" to "Paytm, PhonePe, Amazon Pay balance",
  "meal_card" to "Pluxee (Sodexo), Zeta meal benefits",
  "fastag" to "Toll wallet on your vehicle",
  "cash" to "Money in your pocket",
  "loan" to "Home, car, gold, education or personal loan",
  "lent" to "Money a friend or relative owes you",
  "borrowed" to "Money you owe a person",
)

val ACCOUNT_TYPE_OPTIONS: List<PickerOption> = ACCOUNT_ORDER.map { PickerOption(it, ACCOUNT_TYPE_LABELS.getValue(it), ACCOUNT_ICON.getValue(it), ACCOUNT_HINT[it]) }

private val INVESTMENT_META: Map<String, Pair<String, String>> = mapOf(
  "fd" to ("ms:account_balance" to "Lump sum at a fixed rate"),
  "rd" to ("ms:event_repeat" to "Fixed amount every month"),
  "chit" to ("ms:groups" to "Monthly installments, auction prize"),
  "stock" to ("ms:candlestick_chart" to "Shares in your demat account"),
  "mutual_fund" to ("ms:pie_chart" to "SIP or lump sum"),
  "gold" to ("ms:diamond" to "Jewellery, coins, digital gold or SGB"),
  "ppf" to ("ms:savings" to "Public Provident Fund, 15 years"),
  "epf" to ("ms:badge" to "Employee Provident Fund"),
  "nps" to ("ms:beach_access" to "National Pension System"),
  "bond" to ("ms:receipt_long" to "Government or corporate bonds"),
  "real_estate" to ("ms:home_work" to "Land, flat or house"),
  "crypto" to ("ms:currency_bitcoin" to "Bitcoin and other coins"),
  "other" to ("ms:category" to "Anything else you hold"),
  "corporate_fd" to ("ms:corporate_fare" to "Bajaj, Shriram, Mahindra Finance deposits"),
  "po_td" to ("ms:local_post_office" to "Post office deposit, 1 to 5 years"),
  "po_mis" to ("ms:calendar_month" to "Monthly interest from the post office"),
  "nsc" to ("ms:workspace_premium" to "National Savings Certificate, 5 years"),
  "kvp" to ("ms:filter_2" to "Doubles over a fixed term"),
  "scss" to ("ms:elderly" to "Quarterly interest, age 60+"),
  "ssy" to ("ms:girl" to "For a girl child, up to ₹1.5 lakh a year"),
  "apy" to ("ms:payments" to "Government pension for a fixed monthly amount"),
  "etf" to ("ms:stacked_line_chart" to "Index, gold or silver ETFs"),
  "reit" to ("ms:apartment" to "Embassy, Mindspace, Brookfield, Nexus"),
  "invit" to ("ms:factory" to "Infrastructure investment trusts"),
  "us_stock" to ("ms:public" to "Through Vested, INDmoney and others"),
  "esop" to ("ms:work" to "Employer stock options and RSUs"),
  "digital_gold" to ("ms:smartphone" to "Gold bought in an app, by the gram"),
  "sgb" to ("ms:military_tech" to "Holdings only; no new issues since 2025"),
  "silver" to ("ms:toll" to "Coins, bars or digital silver"),
  "lic" to ("ms:health_and_safety" to "Endowment or money-back policy"),
  "ulip" to ("ms:shield" to "Insurance plus market-linked fund"),
)

/** Each kind's tint, by family (deposits blue, post office red, retirement violet, market green, gold amber, insurance pink): icon in it, tile a soft wash. */
val INVESTMENT_TYPE_COLOR: Map<String, String> = mapOf(
  "fd" to "#1D6FE0", "rd" to "#1D6FE0", "corporate_fd" to "#1D6FE0",
  "po_td" to "#E4572E", "po_mis" to "#E4572E", "nsc" to "#E4572E", "kvp" to "#E4572E", "scss" to "#E4572E", "ssy" to "#E4572E",
  "ppf" to "#7A5AF8", "epf" to "#7A5AF8", "nps" to "#7A5AF8", "apy" to "#7A5AF8",
  "mutual_fund" to "#12A150", "stock" to "#12A150", "etf" to "#12A150", "reit" to "#12A150", "invit" to "#12A150", "bond" to "#12A150", "us_stock" to "#12A150", "esop" to "#12A150",
  "gold" to "#C98A0B", "digital_gold" to "#C98A0B", "sgb" to "#C98A0B", "silver" to "#C98A0B",
  "lic" to "#D6336C", "ulip" to "#D6336C",
  "chit" to "#0E9AA7",
  "real_estate" to "#A1745F",
  "crypto" to "#F7931A",
  "other" to "#8A94A6",
)

val INVESTMENT_TYPE_OPTIONS: List<PickerOption> = INVESTMENT_TYPE_LABELS.map { (t, label) ->
  val (icon, description) = INVESTMENT_META.getValue(t)
  PickerOption(t, label, icon, description)
}

/** Big national banks plus the Tamil Nadu banks, shown first when nothing is typed. */
private val POPULAR = listOf("sbi", "hdfc", "icici", "axis", "kotak", "indian", "iob", "kvb", "cub", "tmb", "canara", "bob", "pnb", "union")
private val KIND_ORDER = listOf("public", "private", "small_finance", "payments", "foreign", "card", "wallet", "lender")

private class BankGroup(val title: String, val banks: List<Bank>)

/**
 * Bank / issuer chooser. Stores the bank's full name as text (the `institution` column), so typed
 * names for banks that aren't listed (co-op banks, RRBs) still work: the sheet offers "Use “…”".
 * `prefer`: kinds listed first, e.g. wallets for a wallet account.
 */
@Composable
fun BankPicker(label: String, value: String, onChange: (String) -> Unit, prefer: List<String> = emptyList(), fallbackIcon: String = "bank") {
  val sheet = rememberSheetRef()
  var query by rememberSaveable { mutableStateOf("") }
  val current = matchBank(value)
  val q = query.trim().lowercase()

  val groups = remember(q, prefer) {
    fun hit(b: Bank) = q.isEmpty() || (listOf(b.name, b.short) + b.aliases).any { it.lowercase().contains(q) }
    val order = prefer + KIND_ORDER.filter { it !in prefer }
    val out = mutableListOf<BankGroup>()
    if (q.isEmpty() && prefer.isEmpty()) out += BankGroup("Popular", POPULAR.mapNotNull { id -> BANKS.find { it.id == id } })
    for (k in order) {
      val banks = BANKS.filter { it.kind == k && hit(it) && (q.isNotEmpty() || prefer.isNotEmpty() || it.id !in POPULAR) }
      if (banks.isNotEmpty()) out += BankGroup(BANK_KIND_LABEL[k] ?: k, banks)
    }
    out
  }

  val pick = { v: String ->
    if (v != value) haptic.selection()
    onChange(v)
    query = ""
    sheet.dismiss()
  }

  val exact = groups.any { g -> g.banks.any { it.name.lowercase() == q } }

  // A row of a FormPanel, like the name under it.
  PickRow(label, current?.short ?: value.ifEmpty { null }, { sheet.present() }) { BankLogo(institution = value, fallback = fallbackIcon, size = 26) }
  Sheet(sheet, title = label, scrollable = true, height = 0.7f) {
    SearchBox(query, { query = it }, "Search banks, cards, wallets")
    if (q.isNotEmpty() && !exact) OptionRow("Use “${query.trim()}”", { pick(query.trim()) }, subtitle = "Not in the list (co-op bank, other)") { BankLogo(fallback = fallbackIcon, size = 36) }
    for (g in groups) Column(Modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.spacedBy(6.dp)) {
      Text(g.title, Modifier.padding(horizontal = 4.dp), Variant.Eyebrow)
      // The popular ones as a grid of logos: they're found by their look.
      if (g.title == "Popular") for (row in g.banks.chunked(3)) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        for (b in row) BankTile(b, current?.id == b.id, Modifier.weight(1f)) { pick(b.name) }
        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
      }
      else for (b in g.banks) OptionRow(
        b.name, { pick(b.name) }, subtitle = b.short.takeIf { it != b.name }, active = current?.id == b.id,
        trailing = if (current?.id == b.id) ({ Icon("check", 18, theme.primary, 2.2f) }) else null,
      ) { BankLogo(bank = b, size = 36) }
    }
  }
}

@Composable
private fun BankTile(b: Bank, on: Boolean, modifier: Modifier, onPress: () -> Unit) {
  val c = theme
  val shape = RoundedCornerShape(14.dp)
  Column(
    modifier.pressable(0.96f, label = b.name, selected = on, onPress = onPress).clip(shape).background(if (on) c.primarySoft else c.surface)
      .border(1.dp, if (on) c.primary else c.line, shape).height(84.dp).padding(8.dp),
    Arrangement.spacedBy(8.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
  ) {
    BankLogo(bank = b, size = 36)
    Text(b.short, variant = Variant.Caption, weight = 500, maxLines = 1)
  }
}
