package com.pettagam.app.db

/**
 * The synced rows. Same tables and columns as the Expo app (its backups merge both ways). `id = ""` means
 * a new row: save() gives it one. Type fields stay plain strings ("bank", "expense", "fd"…), as stored.
 */
sealed interface SyncedRow {
  val id: String
  val createdAt: Long
  val updatedAt: Long
  val deleted: Int
  val table: String

  /** Its own columns, without id / created_at / updated_at / deleted. */
  fun columns(): Row
}

data class Account(
  override val id: String = "", override val createdAt: Long = 0, override val updatedAt: Long = 0, override val deleted: Int = 0,
  val name: String,
  val type: String,
  val institution: String? = null,
  /** Matches SMS ("A/c XX1234", "card ending 1234"). */
  val last4: String? = null,
  /** Bank accounts: the debit card's last 4, which ATM and card-spend alerts quote instead. */
  val cardLast4: String? = null,
  /** Cards and loans: the opening outstanding. */
  val openingBalance: Double = 0.0,
  val creditLimit: Double? = null,
  val billingDay: Int? = null,
  val notes: String? = null,
  val network: String? = null,
  /** Cards: the day the bill must be paid by. Loans: the EMI day. */
  val dueDay: Int? = null,
  val interestRate: Double? = null,
  val emi: Double? = null,
  /** `openingBalance` is what it was at the start of this day (local midnight); older entries don't change the balance. Null: every entry counts. */
  val openingDate: Long? = null,
) : SyncedRow {
  override val table get() = "accounts"
  override fun columns(): Row = mapOf(
    "name" to name, "type" to type, "institution" to institution, "last4" to last4, "card_last4" to cardLast4,
    "opening_balance" to openingBalance, "credit_limit" to creditLimit, "billing_day" to billingDay, "notes" to notes,
    "network" to network, "due_day" to dueDay, "interest_rate" to interestRate, "emi" to emi, "opening_date" to openingDate,
  )
}

fun accountOf(r: Row) = Account(
  r.str("id")!!, r.long("created_at") ?: 0, r.long("updated_at") ?: 0, r.int("deleted") ?: 0,
  r.str("name") ?: "", r.str("type") ?: "bank", r.str("institution"), r.str("last4"), r.str("card_last4"), r.dbl("opening_balance") ?: 0.0,
  r.dbl("credit_limit"), r.int("billing_day"), r.str("notes"), r.str("network"), r.int("due_day"), r.dbl("interest_rate"), r.dbl("emi"), r.long("opening_date"),
)

data class Category(
  override val id: String = "", override val createdAt: Long = 0, override val updatedAt: Long = 0, override val deleted: Int = 0,
  val name: String,
  /** "expense" | "income" */
  val kind: String,
  val color: String,
  /** "ms:…" or "emoji:…" */
  val icon: String? = null,
) : SyncedRow {
  override val table get() = "categories"
  override fun columns(): Row = mapOf("name" to name, "kind" to kind, "color" to color, "icon" to icon)
}

fun categoryOf(r: Row) = Category(
  r.str("id")!!, r.long("created_at") ?: 0, r.long("updated_at") ?: 0, r.int("deleted") ?: 0,
  r.str("name") ?: "", r.str("kind") ?: "expense", r.str("color") ?: "#8E8E93", r.str("icon"),
)

data class Transaction(
  override val id: String = "", override val createdAt: Long = 0, override val updatedAt: Long = 0, override val deleted: Int = 0,
  val accountId: String,
  /** Transfer target (e.g. paying a credit card bill). */
  val toAccountId: String? = null,
  /** "expense" | "income" | "transfer" */
  val type: String,
  val amount: Double,
  val categoryId: String? = null,
  val date: Long,
  val merchant: String? = null,
  val note: String? = null,
  /** "manual" | "sms" | "email" | "statement" | "investment" */
  val source: String = "manual",
  val smsHash: String? = null,
  /** JSON array of tags; read and write through lib/Tags.kt. */
  val tags: String? = null,
  /** How the money moved, from the SMS: "upi" | "card" | … */
  val via: String? = null,
  /** The vehicle an expense was for (the garage). */
  val vehicleId: String? = null,
) : SyncedRow {
  override val table get() = "transactions"
  override fun columns(): Row = mapOf(
    "account_id" to accountId, "to_account_id" to toAccountId, "type" to type, "amount" to amount, "category_id" to categoryId,
    "date" to date, "merchant" to merchant, "note" to note, "source" to source, "sms_hash" to smsHash, "tags" to tags, "via" to via, "vehicle_id" to vehicleId,
  )
}

fun transactionOf(r: Row) = Transaction(
  r.str("id")!!, r.long("created_at") ?: 0, r.long("updated_at") ?: 0, r.int("deleted") ?: 0,
  r.str("account_id") ?: "", r.str("to_account_id"), r.str("type") ?: "expense", r.dbl("amount") ?: 0.0, r.str("category_id"),
  r.long("date") ?: 0, r.str("merchant"), r.str("note"), r.str("source") ?: "manual", r.str("sms_hash"), r.str("tags"), r.str("via"), r.str("vehicle_id"),
)

data class Investment(
  override val id: String = "", override val createdAt: Long = 0, override val updatedAt: Long = 0, override val deleted: Int = 0,
  val type: String,
  val name: String,
  val institution: String? = null,
  val investedAmount: Double = 0.0,
  val currentValue: Double = 0.0,
  val quantity: Double? = null,
  val interestRate: Double? = null,
  val startDate: Long? = null,
  val maturityDate: Long? = null,
  /** Type-specific extras as JSON (lib/Invest.kt). */
  val details: String? = null,
  val notes: String? = null,
) : SyncedRow {
  override val table get() = "investments"
  override fun columns(): Row = mapOf(
    "type" to type, "name" to name, "institution" to institution, "invested_amount" to investedAmount, "current_value" to currentValue,
    "quantity" to quantity, "interest_rate" to interestRate, "start_date" to startDate, "maturity_date" to maturityDate,
    "details" to details, "notes" to notes,
  )
}

fun investmentOf(r: Row) = Investment(
  r.str("id")!!, r.long("created_at") ?: 0, r.long("updated_at") ?: 0, r.int("deleted") ?: 0,
  r.str("type") ?: "other", r.str("name") ?: "", r.str("institution"), r.dbl("invested_amount") ?: 0.0, r.dbl("current_value") ?: 0.0,
  r.dbl("quantity"), r.dbl("interest_rate"), r.long("start_date"), r.long("maturity_date"), r.str("details"), r.str("notes"),
)

data class InvestmentEntry(
  override val id: String = "", override val createdAt: Long = 0, override val updatedAt: Long = 0, override val deleted: Int = 0,
  val investmentId: String,
  /** "buy" | "sell" | "contribution" | "dividend" | "interest" | "payout" | "valuation" */
  val kind: String,
  val date: Long,
  val amount: Double,
  val units: Double? = null,
  val note: String? = null,
  /** The account the money came from or went into, if recorded. */
  val accountId: String? = null,
  /** The transaction recording that money in the account. */
  val txnId: String? = null,
) : SyncedRow {
  override val table get() = "investment_entries"
  override fun columns(): Row = mapOf(
    "investment_id" to investmentId, "kind" to kind, "date" to date, "amount" to amount, "units" to units, "note" to note,
    "account_id" to accountId, "txn_id" to txnId,
  )
}

fun investmentEntryOf(r: Row) = InvestmentEntry(
  r.str("id")!!, r.long("created_at") ?: 0, r.long("updated_at") ?: 0, r.int("deleted") ?: 0,
  r.str("investment_id") ?: "", r.str("kind") ?: "buy", r.long("date") ?: 0, r.dbl("amount") ?: 0.0, r.dbl("units"), r.str("note"),
  r.str("account_id"), r.str("txn_id"),
)

/** A monthly spending limit. categoryId null = the overall budget. */
data class Budget(
  override val id: String = "", override val createdAt: Long = 0, override val updatedAt: Long = 0, override val deleted: Int = 0,
  val categoryId: String? = null,
  val amount: Double,
) : SyncedRow {
  override val table get() = "budgets"
  override fun columns(): Row = mapOf("category_id" to categoryId, "amount" to amount)
}

fun budgetOf(r: Row) = Budget(
  r.str("id")!!, r.long("created_at") ?: 0, r.long("updated_at") ?: 0, r.int("deleted") ?: 0, r.str("category_id"), r.dbl("amount") ?: 0.0,
)

/** Progress is the linked account's balance, or `saved` when none. */
data class Goal(
  override val id: String = "", override val createdAt: Long = 0, override val updatedAt: Long = 0, override val deleted: Int = 0,
  val name: String,
  val target: Double,
  val targetDate: Long? = null,
  val accountId: String? = null,
  val saved: Double = 0.0,
  val notes: String? = null,
) : SyncedRow {
  override val table get() = "goals"
  override fun columns(): Row = mapOf(
    "name" to name, "target" to target, "target_date" to targetDate, "account_id" to accountId, "saved" to saved, "notes" to notes,
  )
}

fun goalOf(r: Row) = Goal(
  r.str("id")!!, r.long("created_at") ?: 0, r.long("updated_at") ?: 0, r.int("deleted") ?: 0,
  r.str("name") ?: "", r.dbl("target") ?: 0.0, r.long("target_date"), r.str("account_id"), r.dbl("saved") ?: 0.0, r.str("notes"),
)

/** A car, bike or scooter in the garage: not an investment, and not part of net worth. Dates are local midnights. */
data class Vehicle(
  override val id: String = "", override val createdAt: Long = 0, override val updatedAt: Long = 0, override val deleted: Int = 0,
  val name: String,
  /** "car" (hatchback) | "suv" | "sedan" | "bike" | "scooter": how it's drawn (components/VehicleArt.kt). */
  val kind: String = "car",
  val number: String? = null,
  val insuranceUntil: Long? = null,
  val pucUntil: Long? = null,
  /** The next service. */
  val serviceOn: Long? = null,
  val rcUntil: Long? = null,
  val taxUntil: Long? = null,
  /** Its FASTag account. */
  val fastagId: String? = null,
  val notes: String? = null,
  /** Its paint, "#hex". */
  val color: String? = null,
  /** The insurance company. */
  val insurer: String? = null,
  /** A third-party policy bought apart from the own-damage one. */
  val thirdPartyUntil: Long? = null,
  val thirdPartyInsurer: String? = null,
) : SyncedRow {
  override val table get() = "vehicles"
  override fun columns(): Row = mapOf(
    "name" to name, "kind" to kind, "number" to number, "insurance_until" to insuranceUntil, "puc_until" to pucUntil, "service_on" to serviceOn,
    "rc_until" to rcUntil, "tax_until" to taxUntil, "fastag_id" to fastagId, "notes" to notes, "color" to color, "insurer" to insurer, "third_party_until" to thirdPartyUntil, "third_party_insurer" to thirdPartyInsurer,
  )
}

fun vehicleOf(r: Row) = Vehicle(
  r.str("id")!!, r.long("created_at") ?: 0, r.long("updated_at") ?: 0, r.int("deleted") ?: 0,
  r.str("name") ?: "", r.str("kind") ?: "car", r.str("number"), r.long("insurance_until"), r.long("puc_until"), r.long("service_on"),
  r.long("rc_until"), r.long("tax_until"), r.str("fastag_id"), r.str("notes"), r.str("color"), r.str("insurer"), r.long("third_party_until"), r.str("third_party_insurer"),
)

val SYNCED_TABLES = listOf("accounts", "categories", "transactions", "investments", "investment_entries", "budgets", "goals", "vehicles")

/** Order = order in the type sheet: deposits, small savings, retirement, market, gold, insurance, other. */
val INVESTMENT_TYPE_LABELS: Map<String, String> = linkedMapOf(
  "fd" to "Fixed Deposit", "rd" to "Recurring Deposit", "corporate_fd" to "Corporate FD", "po_td" to "Post Office Time Deposit",
  "po_mis" to "Post Office Monthly Income", "nsc" to "NSC", "kvp" to "Kisan Vikas Patra", "scss" to "Senior Citizens Savings",
  "ssy" to "Sukanya Samriddhi", "ppf" to "PPF", "epf" to "EPF / VPF", "nps" to "NPS", "apy" to "Atal Pension Yojana",
  "stock" to "Stocks", "mutual_fund" to "Mutual Fund", "etf" to "ETF", "reit" to "REIT", "invit" to "InvIT", "bond" to "Bonds",
  "us_stock" to "US Stocks", "esop" to "ESOP / RSU", "gold" to "Gold", "digital_gold" to "Digital Gold", "sgb" to "Sovereign Gold Bond",
  "silver" to "Silver", "lic" to "LIC / Endowment", "ulip" to "ULIP", "chit" to "Chit Fund", "real_estate" to "Real Estate",
  "crypto" to "Crypto", "other" to "Other",
)

val ACCOUNT_TYPE_LABELS: Map<String, String> = linkedMapOf(
  "bank" to "Bank Account", "overdraft" to "Overdraft", "credit_card" to "Credit Card", "pay_later" to "Pay Later",
  "wallet" to "Wallet", "meal_card" to "Meal Card", "fastag" to "FASTag", "cash" to "Cash", "loan" to "Loan",
  "lent" to "Money Lent", "borrowed" to "Money Borrowed",
)

/** Display order everywhere (Accounts screen, pickers). */
val ACCOUNT_TYPE_ORDER = ACCOUNT_TYPE_LABELS.keys.toList()

/** Money into this account (or off what's owed on it). */
fun Transaction.creditOn(accountId: String) = type == "income" || (type == "transfer" && toAccountId == accountId)

/** Liability accounts: balance = amount owed. */
fun isLiability(t: String) = t == "credit_card" || t == "pay_later" || t == "loan" || t == "borrowed"

/** Liabilities show what is owed, so spending on them raises the balance. `flow` = money in − money out. */
fun balanceOf(t: String, opening: Double, flow: Double) = if (isLiability(t)) opening - flow else opening + flow

/** Owed on a statement cycle: limit, statement day, counted as card dues. */
fun isCardLike(t: String) = t == "credit_card" || t == "pay_later"

/** A person, not an institution: no bank, no SMS matching. */
fun isPersonal(t: String) = t == "lent" || t == "borrowed"
