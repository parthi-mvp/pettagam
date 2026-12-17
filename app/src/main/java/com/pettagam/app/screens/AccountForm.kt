package com.pettagam.app.screens

import com.pettagam.app.ui.RowDivider
import com.pettagam.app.ui.FormRow
import com.pettagam.app.ui.FormPanel
import com.pettagam.app.ui.BigAmount
import com.pettagam.app.components.ACCOUNT_TYPE_COLOR
import com.pettagam.app.components.TypeRow
import com.pettagam.app.components.TypePage
import com.pettagam.app.components.TypeChoices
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pettagam.app.App
import com.pettagam.app.catalog.NETWORKS
import com.pettagam.app.catalog.networkById
import com.pettagam.app.components.ACCOUNT_ICON
import com.pettagam.app.components.ACCOUNT_TYPE_OPTIONS
import com.pettagam.app.components.BankPicker
import com.pettagam.app.components.LoanPanel
import com.pettagam.app.components.NetworkMark
import com.pettagam.app.db.ACCOUNT_TYPE_LABELS
import com.pettagam.app.db.Account
import com.pettagam.app.db.accountBalances
import com.pettagam.app.db.accountEntries
import com.pettagam.app.db.entriesBefore
import com.pettagam.app.db.resetAccount
import com.pettagam.app.db.setSetting
import com.pettagam.app.db.getAccount
import com.pettagam.app.db.isCardLike
import com.pettagam.app.db.isLiability
import com.pettagam.app.db.isPersonal
import com.pettagam.app.db.save
import com.pettagam.app.db.softDelete
import com.pettagam.app.db.useLiveQuery
import com.pettagam.app.lib.haptic
import com.pettagam.app.lib.dateLabel
import com.pettagam.app.lib.money
import com.pettagam.app.lib.parseDate
import com.pettagam.app.lib.toInputDate
import com.pettagam.app.nav.Params
import com.pettagam.app.nav.StackOptions
import com.pettagam.app.nav.router
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.DateField
import com.pettagam.app.ui.DateRow
import com.pettagam.app.ui.DialogButton
import com.pettagam.app.ui.Field
import com.pettagam.app.ui.FormSection
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.Sheet
import com.pettagam.app.ui.SheetRef
import com.pettagam.app.ui.SwitchRow
import com.pettagam.app.ui.ToastAction
import com.pettagam.app.ui.rememberSheetRef
import com.pettagam.app.ui.toast
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.dialog
import com.pettagam.app.ui.pressable
import com.pettagam.app.ui.tap
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToLong

private val NAME_HINT = mapOf(
  "credit_card" to "HDFC Millennia",
  "pay_later" to "Amazon Pay Later",
  "wallet" to "Paytm wallet",
  "meal_card" to "Pluxee meal card",
  "fastag" to "Car FASTag",
  "loan" to "Home loan",
  "overdraft" to "OD against FD",
)

/** Provider kinds listed first in the bank sheet for each account type. */
private val PREFER = mapOf(
  "wallet" to listOf("wallet", "payments"),
  "meal_card" to listOf("wallet"),
  "pay_later" to listOf("wallet", "lender", "card"),
  "loan" to listOf("lender", "public", "private"),
)

/** JS `Number(s.replace(/,/g, ''))` for a non-blank field (NaN for junk), null when blank. */
private fun num(s: String): Double? = if (s.isBlank()) null else s.replace(",", "").trim().toDoubleOrNull() ?: Double.NaN

/** JS String(n): no ".0" on whole numbers. */
private fun str(n: Double) = java.math.BigDecimal.valueOf(n).stripTrailingZeros().toPlainString()

/** A day-of-month field: digits only, two at most. */
private fun day(s: String) = s.filter(Char::isDigit).take(2)

/** Account kinds: the ones people add most as cards, then the rest by family. */
private val CHOICES = TypeChoices(
  ACCOUNT_TYPE_OPTIONS, listOf("bank", "credit_card", "wallet", "cash"),
  listOf("Bank" to listOf("bank", "overdraft"), "Cards & credit" to listOf("credit_card", "pay_later"), "Wallets & prepaid" to listOf("wallet", "meal_card", "fastag"),
    "Cash" to listOf("cash"), "Loans & people" to listOf("loan", "lent", "borrowed")),
  ACCOUNT_TYPE_COLOR, "Search, like credit card or FASTag",
)

/** Step one of a new account. The form for that kind takes its place, so Save goes back to where this began. */
@Composable
fun AccountTypeScreen(@Suppress("UNUSED_PARAMETER") p: Params) = TypePage(CHOICES, "New account") { router.replace("/account-form", "type" to it) }

/** What the "Balance as of" day does, and which day to pick. */
private fun asOfHint(type: String, set: Boolean, older: Int) = listOfNotNull(
  if (set) "Entries before this day stay in your history but don’t change the balance." else "Optional. Pick the day the amount above is for, and older entries won’t change it.",
  if (isCardLike(type)) "For a card, use a statement’s total due and the day after its statement date." else null,
  if (older > 0) "$older older ${if (older == 1) "entry doesn’t" else "entries don’t"} count in this balance." else null,
).joinToString(" ")

private fun isWholeDay(n: Double) = n.isFinite() && n == floor(n) && n >= 1 && n <= 31

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccountFormScreen(p: Params) {
  val id = p["id"]
  // Besides `id` (edit), the assistant can open this filled in; nothing is added until Save.
  var type by rememberSaveable { mutableStateOf(p["type"]?.takeIf { it in ACCOUNT_TYPE_LABELS } ?: "bank") }
  var name by rememberSaveable { mutableStateOf(p["name"]?.ifEmpty { null } ?: "") }
  var institution by rememberSaveable { mutableStateOf(p["institution"]?.ifEmpty { null } ?: "") }
  var last4 by rememberSaveable { mutableStateOf(p["last4"]?.ifEmpty { null } ?: "") }
  var cardLast4 by rememberSaveable { mutableStateOf(p["cardLast4"]?.ifEmpty { null } ?: "") }
  var opening by rememberSaveable { mutableStateOf(p["opening"]?.ifEmpty { null } ?: "") }
  var since by rememberSaveable { mutableStateOf(p["since"] ?: "") } // the day the opening balance is for; empty = every entry counts
  var limit by rememberSaveable { mutableStateOf(p["limit"]?.ifEmpty { null } ?: "") }
  var billingDay by rememberSaveable { mutableStateOf(p["billingDay"]?.ifEmpty { null } ?: "") }
  var notes by rememberSaveable { mutableStateOf(p["notes"]?.ifEmpty { null } ?: "") }
  var network by rememberSaveable { mutableStateOf(networkById(p["network"])?.id) }
  var dueDay by rememberSaveable { mutableStateOf(p["dueDay"]?.ifEmpty { null } ?: "") }
  var rate by rememberSaveable { mutableStateOf(p["rate"]?.ifEmpty { null } ?: "") }
  var emi by rememberSaveable { mutableStateOf(p["emi"]?.ifEmpty { null } ?: "") }
  var loaded by rememberSaveable { mutableStateOf(false) }
  // One save per visit: a double tap must not add the row twice or go back two screens.
  var saving by remember { mutableStateOf(false) }
  val balances = useLiveQuery(listOf("accounts", "transactions")) { d -> accountBalances(d) }.data
  val balance = if (id != null) balances?.get(id) else null
  val sinceMs = parseDate(since)
  val older = useLiveQuery(listOf("transactions"), id to sinceMs) { d -> if (id != null && sinceMs != null) entriesBefore(d, id, sinceMs) else 0 }.data ?: 0

  LaunchedEffect(id) {
    if (id == null || loaded) return@LaunchedEffect
    App.dbReady.await()
    val a = getAccount(App.db, id) ?: return@LaunchedEffect
    type = a.type
    name = a.name
    institution = a.institution ?: ""
    last4 = a.last4 ?: ""
    cardLast4 = a.cardLast4 ?: ""
    opening = str(a.openingBalance)
    since = toInputDate(a.openingDate)
    limit = a.creditLimit?.let(::str) ?: ""
    billingDay = a.billingDay?.toString() ?: ""
    notes = a.notes ?: ""
    network = networkById(a.network)?.id
    dueDay = a.dueDay?.toString() ?: ""
    rate = a.interestRate?.let(::str) ?: ""
    emi = a.emi?.let(::str) ?: ""
    loaded = true
  }

  val liability = isLiability(type)
  val personal = isPersonal(type)
  // Bank accounts usually come with a debit card whose number ATM and shop alerts quote.
  val hasDebitCard = type == "bank" || type == "overdraft"

  fun onSave() {
    if (saving) return
    if (name.isBlank()) return dialog("Enter a name", "e.g. \"HDFC Savings\" or \"ICICI Amazon Pay card\"")
    if (last4.isNotEmpty() && !Regex("^\\d{3,4}$").matches(last4)) return dialog("Last digits should be 3–4 numbers")
    if (hasDebitCard && cardLast4.isNotEmpty() && !Regex("^\\d{4}$").matches(cardLast4)) return dialog("Debit card digits should be 4 numbers")
    // The server rejects these (numeric(14,2), day 1–31); a rejected row would stall every upload.
    val amounts = listOf(num(opening), if (isCardLike(type)) num(limit) else null)
    if (amounts.any { it != null && !(abs(it) < 1e12) }) return dialog("Enter amounts as plain numbers", "e.g. 25000 or -1500.50")
    val from = parseDate(since)
    if (from != null && from > System.currentTimeMillis()) return dialog("Pick today or an earlier day", "Entries before the “Balance as of” day don’t count.")
    val day = if (isCardLike(type)) num(billingDay) else null
    if (day != null && !isWholeDay(day)) return dialog("Statement day should be 1–31")
    val loan = type == "loan"
    val due = if (isCardLike(type) || loan) num(dueDay) else null
    if (due != null && !isWholeDay(due)) return dialog(if (loan) "EMI day should be 1–31" else "Payment due day should be 1–31")
    val r = if (loan) num(rate) else null
    if (r != null && !(r >= 0 && r < 100)) return dialog("Interest rate should be a % a year, e.g. 8.5")
    val e = if (loan) num(emi) else null
    if (e != null && !(e > 0 && e < 1e12)) return dialog("Enter the EMI as a plain number")
    saving = true
    App.scope.launch {
      save(
        App.db,
        Account(
          id = id ?: "",
          type = type,
          name = name.trim(),
          institution = if (personal) null else institution.trim().ifEmpty { null },
          last4 = if (personal || type == "cash") null else last4.ifEmpty { null },
          cardLast4 = if (hasDebitCard) cardLast4.ifEmpty { null } else null,
          openingBalance = num(opening) ?: 0.0,
          creditLimit = if (isCardLike(type)) num(limit) else null,
          billingDay = day?.toInt(),
          notes = notes.trim().ifEmpty { null },
          // A bank account's network is its debit card's; cash, wallets, loans and people have none.
          network = if (isCardLike(type) || hasDebitCard) network else null,
          dueDay = due?.toInt(),
          interestRate = r,
          emi = e,
          openingDate = from,
        ),
      )
      router.back()
    }
  }

  val reset = rememberSheetRef()
  fun onDelete() = dialog(
    "Delete account?", "Its transactions stay but will show without an account.",
    listOf(
      DialogButton("Cancel", "cancel"),
      DialogButton("Delete", "destructive") {
        App.scope.launch {
          softDelete(App.db, "accounts", id!!)
          router.back()
        }
      },
    ),
  )

  Screen(footer = { Button(if (id != null) "Save changes" else "Add account", { onSave() }, size = ButtonSize.Lg, fullWidth = true, icon = if (id != null) "check" else "plus") }) {
    StackOptions(title = if (id != null) "Edit account" else "New account")
    TypeRow(CHOICES, type) { type = it }

    Column(Modifier.fillMaxWidth().padding(top = 10.dp), Arrangement.spacedBy(2.dp)) {
      Text(
        if (type == "lent") "They owe you" else if (type == "borrowed") "You owe" else (if (liability) "Outstanding " else "Balance ") + if (sinceMs != null) "at the start of ${dateLabel(sinceMs)}" else "now",
        variant = Variant.Eyebrow,
      )
      BigAmount(opening, { opening = it }, "Opening balance in rupees", signed = !liability && !personal)
      if (sinceMs == null) Text("Starting point; transactions you add from now on adjust it.", variant = Variant.Small)
    }
    FormPanel(null, asOfHint(type, sinceMs != null, older)) {
      DateRow("Balance as of", since, { since = it })
      if (sinceMs != null) {
        RowDivider()
        Box(Modifier.fillMaxWidth().tap { since = "" }.padding(horizontal = 16.dp, vertical = 12.dp)) { Text("Remove the date, count every entry", variant = Variant.Label, tone = Tone.Primary) }
      }
    }

    val institutional = type != "cash" && !personal
    FormPanel(
      "Details",
      if (!institutional) null
      else if (hasDebitCard) "The last 4 digits match “A/c XX1234” alerts, and ATM or card alerts like “Debit Card XX5678”."
      else "The last 4 digits match alerts like “A/c XX1234” or “card ending 1234”.",
    ) {
      if (institutional) {
        BankPicker(
          label = if (type == "loan") "Lender" else if (type == "wallet" || type == "meal_card" || type == "pay_later") "Provider" else "Bank / issuer",
          value = institution,
          onChange = { institution = it },
          prefer = PREFER[type] ?: emptyList(),
          fallbackIcon = ACCOUNT_ICON[type] ?: "bank",
        )
        RowDivider()
      }
      FormRow(if (personal) "Person" else "Name", name, { name = it }, placeholder = if (personal) "Ravi (college friend)" else NAME_HINT[type] ?: "SBI Savings")
      if (institutional) {
        RowDivider()
        FormRow(if (isCardLike(type)) "Card last 4" else "Account last 4", last4, { last4 = it.filter(Char::isDigit).take(4) }, number = true, placeholder = "1234")
        if (hasDebitCard) {
          RowDivider()
          FormRow("Debit card last 4", cardLast4, { cardLast4 = it.filter(Char::isDigit).take(4) }, number = true, placeholder = "5678")
        }
      }
    }

    if (isCardLike(type)) FormPanel("Card", "The due day drives the bill reminders.") {
      FormRow("Credit limit", limit, { limit = it }, money = true, placeholder = "0")
      RowDivider()
      FormRow("Statement day", billingDay, { billingDay = day(it) }, number = true, placeholder = "1–31")
      RowDivider()
      FormRow("Payment due day", dueDay, { dueDay = day(it) }, number = true, placeholder = "1–31")
    }

    if (type == "loan") FormPanel("Loan") {
      FormRow("EMI", emi, { emi = it }, money = true, placeholder = "24500")
      RowDivider()
      FormRow("Interest a year", rate, { rate = it }, number = true, suffix = "%", placeholder = "8.5")
      RowDivider()
      FormRow("EMI day", dueDay, { dueDay = day(it) }, number = true, placeholder = "1–31")
    }

    val emiN = num(emi)
    if (type == "loan" && balance != null && balance > 0 && emiN != null && emiN != 0.0 && !emiN.isNaN()) {
      FormSection("Payoff") {
        LoanPanel(outstanding = balance, rate = num(rate) ?: 0.0, emi = emiN)
      }
    }

    if (personal && id != null && balance != null) {
      FormSection(if (type == "lent") "They owe you" else "You owe") {
        Text(if (abs(balance) < 0.5) "All settled" else money(balance), tone = Tone.Default, weight = 500, tabular = true)
        if (balance >= 0.5) {
          val owed = ((balance * 100).roundToLong() / 100.0).let(::str)
          Button(
            if (type == "lent") "They paid me back" else "I paid them back",
            {
              // Paid back = money moves between this person and one of your accounts (you pick which).
              if (type == "lent") router.push("/transaction-form", "type" to "transfer", "accountId" to id, "amount" to owed)
              else router.push("/transaction-form", "type" to "transfer", "toAccountId" to id, "amount" to owed)
            },
            variant = ButtonVariant.Secondary, fullWidth = true,
          )
        }
        Text("Lent more, or paid part of it? Add a transfer between this person and your account, for any amount.", variant = Variant.Caption)
      }
    }

    if (isCardLike(type) || hasDebitCard) {
      FormSection(if (hasDebitCard) "Debit card network" else "Card network") {
        FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
          for (n in NETWORKS) {
            val active = n.id == network
            val shape = RoundedCornerShape(12.dp)
            Column(
              Modifier.fillMaxWidth(0.23f).pressable(0.96f, label = n.name, role = Role.RadioButton, selected = active) {
                haptic.selection()
                network = if (active) null else n.id // tap again to clear
              }.clip(shape).background(theme.surface).border(1.5.dp, if (active) theme.primary else theme.line, shape).height(56.dp),
              Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
              Alignment.CenterHorizontally,
            ) {
              NetworkMark(n.id, height = 16, tone = "surface")
              Text(if (n.id == "amex") "Amex" else n.name, variant = Variant.Caption, maxLines = 1, weight = if (active) 600 else 400)
            }
          }
        }
        Text("Shown on the card in Accounts. Card alerts that name it fill it in for you.", variant = Variant.Caption)
      }
    }

    FormSection { Field("Notes", notes, { notes = it }, multiline = true, placeholder = "Customer ID, branch, anything to remember") }

    if (id != null) {
      Box(Modifier.fillMaxWidth().tap { reset.present() }.padding(vertical = 10.dp), Alignment.Center) {
        Text("Clear all entries and start again", variant = Variant.Label, tone = Tone.Danger)
      }
      Box(Modifier.fillMaxWidth().tap { onDelete() }.padding(vertical = 10.dp), Alignment.Center) {
        Text("Delete account", variant = Variant.Label, tone = Tone.Danger)
      }
    }
  }
  if (id != null) ResetAccountSheet(reset, id)
}

/** Clears one account's entries and gives it a new starting balance. Can be undone from the message that follows. */
@Composable
private fun ResetAccountSheet(sheet: SheetRef, id: String) {
  val entries = useLiveQuery(listOf("transactions", "accounts"), id) { accountEntries(it, id) }.data
  val account = useLiveQuery(listOf("accounts"), id) { getAccount(it, id) }.data
  var moves by remember { mutableStateOf(true) }
  var opening by remember(account?.openingBalance) { mutableStateOf(account?.openingBalance?.let(::str) ?: "") }
  var since by remember(account?.openingDate) { mutableStateOf(toInputDate(account?.openingDate)) }
  if (entries == null || account == null) return
  val ids = if (moves) entries.own + entries.transfers else entries.own
  val start = if (opening.isBlank()) 0.0 else num(opening) ?: 0.0
  val valid = abs(start) < 1e12 // false for NaN too
  val what = "${ids.size} ${if (ids.size == 1) "entry" else "entries"}"
  Sheet(sheet, "Clear ${account.name}?", "The account stays. Its entries are deleted, here and on your other synced phones.", scrollable = true, full = true) {
    if (entries.transfers.isNotEmpty()) SwitchRow(
      "Delete its ${entries.transfers.size} transfer${if (entries.transfers.size == 1) "" else "s"} too", moves, { moves = it },
      description = if (entries.others.isEmpty()) "Investments keep their own records." else if (moves) "The balance of ${entries.others.joinToString(", ")} changes too, because the transfers go from there as well." else "They stay, and still count in this account’s balance.",
    )
    Field(
      if (isLiability(account.type)) "Owed at the start" else "Balance at the start", opening, { opening = it }, prefix = "₹", keyboard = KeyboardType.Decimal,
      error = if (valid) null else "Enter a plain number, e.g. 25000",
      hint = "What it was just before the first entry you’ll add. For a statement: its opening balance, or a card’s previous dues.",
    )
    val from = parseDate(since)
    val future = from != null && from > System.currentTimeMillis()
    DateField("Balance as of (optional)", since, { since = it }, hint = if (future) "Pick today or an earlier day." else "Entries before this day won’t change the balance.${if (isCardLike(account.type)) " For a card’s previous dues, the day after the previous statement." else ""}")
    if (from != null) Text("Remove the date", Modifier.tap { since = "" }.padding(vertical = 6.dp), Variant.Label, tone = Tone.Primary)
    Button("Clear $what", {
      App.scope.launch {
        val undo = resetAccount(App.db, id, ids, start, from)
        setSetting(App.db, statementKey(id), null)
        haptic.success()
        sheet.dismiss()
        router.back() // the form still holds the old starting balance; saving it would put it back
        toast.success("${account.name} cleared", "$what deleted", ToastAction("Undo") { App.scope.launch { undo() } }, 10_000)
      }
    }, variant = ButtonVariant.Danger, fullWidth = true, enabled = valid && !future)
  }
}
