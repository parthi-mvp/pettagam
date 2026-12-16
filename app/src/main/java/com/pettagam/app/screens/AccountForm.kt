package com.pettagam.app.screens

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
import com.pettagam.app.components.OptionPicker
import com.pettagam.app.db.Account
import com.pettagam.app.db.accountBalances
import com.pettagam.app.db.getAccount
import com.pettagam.app.db.isCardLike
import com.pettagam.app.db.isLiability
import com.pettagam.app.db.isPersonal
import com.pettagam.app.db.save
import com.pettagam.app.db.softDelete
import com.pettagam.app.db.useLiveQuery
import com.pettagam.app.lib.haptic
import com.pettagam.app.lib.money
import com.pettagam.app.nav.Params
import com.pettagam.app.nav.StackOptions
import com.pettagam.app.nav.router
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.DialogButton
import com.pettagam.app.ui.Field
import com.pettagam.app.ui.FormSection
import com.pettagam.app.ui.Screen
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

private fun isWholeDay(n: Double) = n.isFinite() && n == floor(n) && n >= 1 && n <= 31

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccountFormScreen(p: Params) {
  val id = p["id"]
  var type by rememberSaveable { mutableStateOf("bank") }
  var name by rememberSaveable { mutableStateOf("") }
  var institution by rememberSaveable { mutableStateOf("") }
  var last4 by rememberSaveable { mutableStateOf("") }
  var cardLast4 by rememberSaveable { mutableStateOf("") }
  var opening by rememberSaveable { mutableStateOf("") }
  var limit by rememberSaveable { mutableStateOf("") }
  var billingDay by rememberSaveable { mutableStateOf("") }
  var notes by rememberSaveable { mutableStateOf("") }
  var network by rememberSaveable { mutableStateOf<String?>(null) }
  var dueDay by rememberSaveable { mutableStateOf("") }
  var rate by rememberSaveable { mutableStateOf("") }
  var emi by rememberSaveable { mutableStateOf("") }
  var loaded by rememberSaveable { mutableStateOf(false) }
  // One save per visit: a double tap must not add the row twice or go back two screens.
  var saving by remember { mutableStateOf(false) }
  val balances = useLiveQuery(listOf("accounts", "transactions")) { d -> accountBalances(d) }.data
  val balance = if (id != null) balances?.get(id) else null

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
        ),
      )
      router.back()
    }
  }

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

  Screen(footer = { Button(if (id != null) "Save changes" else "Add account", { onSave() }, size = ButtonSize.Lg, fullWidth = true) }) {
    StackOptions(title = if (id != null) "Edit account" else "New account")
    FormSection {
      OptionPicker(label = "Account type", options = ACCOUNT_TYPE_OPTIONS, value = type, onChange = { type = it })
      Field(
        if (personal) "Person" else "Name", name, { name = it },
        placeholder = if (personal) "Ravi (college friend)" else NAME_HINT[type] ?: "SBI Savings",
      )
      if (type != "cash" && !personal) {
        BankPicker(
          label = if (type == "loan") "Lender" else if (type == "wallet" || type == "meal_card" || type == "pay_later") "Provider" else "Bank / issuer",
          value = institution,
          onChange = { institution = it },
          prefer = PREFER[type] ?: emptyList(),
          fallbackIcon = ACCOUNT_ICON[type] ?: "bank",
        )
      }
    }

    FormSection("Balance") {
      Field(
        if (type == "lent") "Amount they owe you" else if (type == "borrowed") "Amount you owe" else if (liability) "Current outstanding" else "Current balance",
        opening, { opening = it }, prefix = "₹", keyboard = KeyboardType.Text, placeholder = "0",
        hint = "Starting point; transactions you add from now on adjust it.",
      )
      if (isCardLike(type)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          Field("Credit limit", limit, { limit = it }, Modifier.weight(1f), prefix = "₹", keyboard = KeyboardType.Decimal, placeholder = "0")
          Field("Statement day", billingDay, { billingDay = it }, Modifier.weight(1f), keyboard = KeyboardType.Number, maxLength = 2, placeholder = "1–31")
        }
        Field(
          "Payment due day", dueDay, { dueDay = it }, keyboard = KeyboardType.Number, maxLength = 2, placeholder = "1–31",
          hint = "The day each month the bill must be paid by. Used for reminders.",
        )
      }
      if (type == "loan") {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          Field("EMI", emi, { emi = it }, Modifier.weight(1f), prefix = "₹", keyboard = KeyboardType.Decimal, placeholder = "24500")
          Field("Interest % a year", rate, { rate = it }, Modifier.weight(1f), keyboard = KeyboardType.Decimal, placeholder = "8.5")
        }
        Field("EMI day", dueDay, { dueDay = it }, keyboard = KeyboardType.Number, maxLength = 2, placeholder = "1–31", hint = "The day the EMI is paid each month.")
      }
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

    if (type != "cash" && !personal) {
      FormSection("SMS matching") {
        if (hasDebitCard) {
          Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Field("Account last 4", last4, { last4 = it }, Modifier.weight(1f), keyboard = KeyboardType.Number, maxLength = 4, placeholder = "1234")
            Field("Debit card last 4", cardLast4, { cardLast4 = it }, Modifier.weight(1f), keyboard = KeyboardType.Number, maxLength = 4, placeholder = "5678")
          }
        } else {
          Field(
            if (isCardLike(type)) "Card last 4 digits" else "Account last 4 digits", last4, { last4 = it },
            keyboard = KeyboardType.Number, maxLength = 4, placeholder = "1234",
          )
        }
        Text(
          if (hasDebitCard) "Matches “A/c XX1234” alerts, and ATM or card alerts like “Debit Card XX5678”."
          else "Matches bank alerts like “A/c XX1234” or “card ending 1234”.",
          variant = Variant.Caption, tone = Tone.Subtle,
        )
      }
    }

    FormSection("Notes") {
      Field("Anything to remember", notes, { notes = it }, multiline = true, placeholder = "Optional")
    }

    if (id != null) {
      Box(Modifier.fillMaxWidth().tap { onDelete() }.padding(vertical = 10.dp), Alignment.Center) {
        Text("Delete account", variant = Variant.Label, tone = Tone.Danger)
      }
    }
  }
}
