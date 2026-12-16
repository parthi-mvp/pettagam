package com.pettagam.app.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
  "bank" to "bank", "overdraft" to "bank", "credit_card" to "card", "pay_later" to "card", "wallet" to "coin", "meal_card" to "coffee",
  "fastag" to "fuel", "cash" to "coin", "loan" to "receipt", "lent" to "refund", "borrowed" to "transfer",
)

private class AccountGroup(val title: String, val accounts: List<Account>)

/** Account chooser: same closed row; the sheet lists accounts grouped by type with bank · ••last4 under each. */
@Composable
fun AccountPicker(label: String, accounts: List<Account>, value: String?, onChange: (String) -> Unit) {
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

  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
    Text(label, variant = Variant.Small)
    PickerRow(
      label, if (current != null) current.name + (if (!current.last4.isNullOrEmpty()) " ••${current.last4}" else "") else "Choose an account",
      if (current != null) ACCOUNT_ICON[current.type] ?: "bank" else "bank", current != null, { sheet.present() },
      if (current != null) ({ BankLogo(institution = current.institution, fallback = ACCOUNT_ICON[current.type] ?: "bank", size = 28) }) else null,
    )
    Sheet(sheet, title = label, scrollable = true) {
      Column(Modifier.fillMaxWidth().padding(bottom = 16.dp), Arrangement.spacedBy(16.dp)) {
        if (accounts.size > SEARCH_FROM_ACCOUNTS) SearchBox(query, { query = it }, "Search accounts")
        for (g in groups) Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
          Text(g.title, Modifier.padding(horizontal = 4.dp), Variant.Eyebrow)
          for (a in g.accounts) OptionRow(
            a.name, { pick(a.id) }, subtitle = listOf(a.institution, if (!a.last4.isNullOrEmpty()) "••${a.last4}" else null).filter { !it.isNullOrEmpty() }.joinToString(" · "),
            active = a.id == value,
          ) { BankLogo(institution = a.institution, fallback = ACCOUNT_ICON[a.type] ?: "bank") }
        }
        if (groups.isEmpty()) NoMatch("account", query)
      }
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
    modifier.fillMaxWidth(0.23f).pressable(0.95f, label = label, role = Role.RadioButton, selected = active, onPress = onPress).clip(shape)
      .background(if (active) color.copy(alpha = 0x1f / 255f) else theme.surface).border(1.5.dp, if (active) color else Color.Transparent, shape)
      .padding(horizontal = 4.dp, vertical = 8.dp),
    Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally,
  ) {
    IconTile(categoryIcon(option.label, null, option.icon), color = option.color?.let { hex(it) }, size = 30)
    Text(option.label, variant = Variant.Caption, align = TextAlign.Center, tone = Tone.Default, weight = if (active) 500 else 400, maxLines = 2)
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

/**
 * Accounts as compact two-column tiles (logo, name, type · ••digits), for picking inside another
 * sheet. Accounts the SMS `digits` match come first and say so, then the ones you use most.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccountGrid(accounts: List<Account>, value: String?, onPick: (String) -> Unit, digits: String? = null) {
  val c = theme
  val usage = useUsage("account_id")
  var query by remember { mutableStateOf("") }
  val q = query.trim().lowercase()
  fun matches(a: Account) = !digits.isNullOrEmpty() && (a.last4 == digits || a.cardLast4 == digits)
  val sorted = accounts.filter { accountHit(it, q) }.sortedWith(
    compareByDescending<Account> { matches(it) }.thenByDescending { usage[it.id] ?: 0 }.thenBy { ACCOUNT_ORDER.indexOf(it.type) },
  )
  if (accounts.isEmpty()) return Text("Add an account first (More → Accounts).", variant = Variant.Small)
  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
    if (accounts.size > SEARCH_FROM_ACCOUNTS) SearchBox(query, { query = it }, "Search accounts")
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
      for (a in sorted) {
        val active = a.id == value
        val digitsText = if (!a.last4.isNullOrEmpty()) "••${a.last4}" else null
        val sub = if (matches(a)) "Matches ••$digits" else listOf(ACCOUNT_TYPE_LABELS[a.type], digitsText).filter { !it.isNullOrEmpty() }.joinToString(" · ")
        val shape = RoundedCornerShape(12.dp)
        Row(
          Modifier.fillMaxWidth(0.485f)
            .pressable(0.97f, label = "${a.name}${if (!a.last4.isNullOrEmpty()) ", ending ${a.last4}" else ""}${if (matches(a)) ", matches the SMS" else ""}", role = Role.RadioButton, selected = active) { onPick(a.id) }
            .clip(shape).background(if (active) c.primarySoft else c.surface).border(1.dp, if (active) c.primary else c.line, shape).padding(8.dp),
          Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
        ) {
          BankLogo(institution = a.institution, fallback = ACCOUNT_ICON[a.type] ?: "bank", size = 28)
          Column(Modifier.weight(1f)) {
            Text(a.name, weight = 500, color = if (active) c.primaryFg else null, maxLines = 1)
            Text(sub, variant = Variant.Caption, tone = if (matches(a)) Tone.Brass else null, maxLines = 1)
          }
          if (active) Box(Modifier.size(16.dp).background(c.primary, CircleShape), Alignment.Center) { Icon("check", 10, c.onPrimary, 3f) }
        }
      }
    }
    if (q.isNotEmpty() && sorted.isEmpty()) NoMatch("account", query)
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
  "fd" to ("bank" to "Lump sum at a fixed rate"),
  "rd" to ("repeat" to "Fixed amount every month"),
  "chit" to ("chit" to "Monthly installments, auction prize"),
  "stock" to ("trend" to "Shares in your demat account"),
  "mutual_fund" to ("pie" to "SIP or lump sum"),
  "gold" to ("coin" to "Jewellery, coins, digital gold or SGB"),
  "ppf" to ("lock" to "Public Provident Fund, 15 years"),
  "epf" to ("lock" to "Employee Provident Fund"),
  "nps" to ("lock" to "National Pension System"),
  "bond" to ("receipt" to "Government or corporate bonds"),
  "real_estate" to ("house" to "Land, flat or house"),
  "crypto" to ("coin" to "Bitcoin and other coins"),
  "other" to ("bulb" to "Anything else you hold"),
  "corporate_fd" to ("bank" to "Bajaj, Shriram, Mahindra Finance deposits"),
  "po_td" to ("mail" to "Post office deposit, 1 to 5 years"),
  "po_mis" to ("mail" to "Monthly interest from the post office"),
  "nsc" to ("mail" to "National Savings Certificate, 5 years"),
  "kvp" to ("mail" to "Doubles over a fixed term"),
  "scss" to ("mail" to "Quarterly interest, age 60+"),
  "ssy" to ("heart" to "For a girl child, up to ₹1.5 lakh a year"),
  "apy" to ("lock" to "Government pension for a fixed monthly amount"),
  "etf" to ("trend" to "Index, gold or silver ETFs"),
  "reit" to ("house" to "Embassy, Mindspace, Brookfield, Nexus"),
  "invit" to ("trend" to "Infrastructure investment trusts"),
  "us_stock" to ("trend" to "Through Vested, INDmoney and others"),
  "esop" to ("gift" to "Employer stock options and RSUs"),
  "digital_gold" to ("coin" to "Gold bought in an app, by the gram"),
  "sgb" to ("coin" to "Holdings only; no new issues since 2025"),
  "silver" to ("coin" to "Coins, bars or digital silver"),
  "lic" to ("lock" to "Endowment or money-back policy"),
  "ulip" to ("lock" to "Insurance plus market-linked fund"),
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

  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
    Text(label, variant = Variant.Small)
    PickerRow(
      label, current?.name ?: value.ifEmpty { "Choose bank or issuer" }, fallbackIcon, value.isNotEmpty(), { sheet.present() },
      if (value.isNotEmpty()) ({ BankLogo(institution = value, fallback = fallbackIcon, size = 28) }) else null,
    )
    Sheet(sheet, title = label, scrollable = true) {
      Column(Modifier.fillMaxWidth().padding(bottom = 16.dp), Arrangement.spacedBy(16.dp)) {
        SearchBox(query, { query = it }, "Search banks, cards, wallets")
        if (q.isNotEmpty() && !exact) OptionRow("Use “${query.trim()}”", { pick(query.trim()) }, subtitle = "Not in the list (co-op bank, other)") { BankLogo(fallback = fallbackIcon, size = 36) }
        for (g in groups) Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
          Text(g.title, Modifier.padding(horizontal = 4.dp), Variant.Eyebrow)
          for (b in g.banks) OptionRow(b.name, { pick(b.name) }, active = current?.id == b.id) { BankLogo(bank = b, size = 36) }
        }
      }
    }
  }
}
