package com.pettagam.app.db

import com.pettagam.app.catalog.CATEGORY_COLORS
import com.pettagam.app.lib.CashFlow
import com.pettagam.app.lib.loanOwed
import com.pettagam.app.lib.parseTags
import com.pettagam.app.lib.replaceTag
import com.pettagam.app.lib.tagsColumn
import com.pettagam.app.sync.changedColumns
import java.util.UUID

/**
 * Insert or update a row. Each column that actually changed gets a fresh clock (field_clock), so another
 * phone's edit to a different column of the same row survives the merge (sync/Crdt.kt). Row and clocks are
 * written together: a crash can't leave an edit that never uploads.
 */
suspend fun save(db: Db, data: SyncedRow, silent: Boolean = false): String {
  val now = System.currentTimeMillis()
  val id = data.id.ifEmpty { UUID.randomUUID().toString() }
  val table = data.table
  val changed = db.transaction { txn ->
    val existing = txn.first("SELECT * FROM $table WHERE id = ?", listOf(id))
    val row: Row = data.columns() + mapOf("id" to id, "created_at" to (existing?.get("created_at") ?: now), "updated_at" to now, "deleted" to 0L)
    val cols = changedColumns(existing, row)
    if (existing != null && cols.isEmpty()) return@transaction false // nothing changed: no clock, nothing to back up
    upsertRaw(txn, table, row)
    stampFields(txn, table, id, cols, nextClock(txn))
    true
  }
  if (changed && !silent) emitChange(table)
  return id
}

/** One id per SMS, the same on every phone, so one alert imported on two phones is one entry after sync. */
fun smsTransactionId(smsHash: String) = "sms-$smsHash"

/** An id from kind and name, the same on every phone; null when the name has no letters or digits, or it's taken. */
suspend fun newCategoryId(db: Db, kind: String, name: String): String? {
  val slug = name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
  if (slug.isEmpty()) return null
  val id = if (kind == "income") "cat-in-$slug" else "cat-$slug"
  return if (db.first("SELECT 1 FROM categories WHERE id = ?", listOf(id)) != null) null else id
}

/** Write a row exactly as given, without clocks (sync merge stamps the remote clocks itself). */
suspend fun upsertRaw(db: Db, table: String, row: Row) {
  val cols = row.keys.toList()
  val updates = cols.filter { it != "id" }.joinToString(", ") { "$it = excluded.$it" }
  db.run(
    "INSERT INTO $table (${cols.joinToString(", ")}) VALUES (${cols.joinToString(", ") { "?" }}) ON CONFLICT(id) DO UPDATE SET $updates",
    cols.map { row[it] },
  )
}

suspend fun softDelete(db: Db, table: String, id: String) {
  db.transaction { txn ->
    val clock = nextClock(txn)
    val now = System.currentTimeMillis()
    txn.run("UPDATE $table SET deleted = 1, updated_at = ? WHERE id = ?", listOf(now, id))
    stampFields(txn, table, id, listOf("deleted"), clock)
    if (table == "investments") {
      val entries = txn.all("SELECT id FROM investment_entries WHERE investment_id = ? AND deleted = 0", listOf(id))
      txn.run("UPDATE investment_entries SET deleted = 1, updated_at = ? WHERE investment_id = ?", listOf(now, id))
      for (e in entries) stampFields(txn, "investment_entries", e.str("id")!!, listOf("deleted"), clock)
    }
  }
  emitChange(table)
}

private suspend fun byId(db: Db, table: String, id: String) = db.first("SELECT * FROM $table WHERE id = ? AND deleted = 0", listOf(id))
suspend fun getAccount(db: Db, id: String) = byId(db, "accounts", id)?.let(::accountOf)
suspend fun getCategory(db: Db, id: String) = byId(db, "categories", id)?.let(::categoryOf)
suspend fun getTransaction(db: Db, id: String) = byId(db, "transactions", id)?.let(::transactionOf)
suspend fun getInvestment(db: Db, id: String) = byId(db, "investments", id)?.let(::investmentOf)
suspend fun getInvestmentEntry(db: Db, id: String) = byId(db, "investment_entries", id)?.let(::investmentEntryOf)
suspend fun getBudget(db: Db, id: String) = byId(db, "budgets", id)?.let(::budgetOf)
suspend fun getGoal(db: Db, id: String) = byId(db, "goals", id)?.let(::goalOf)
suspend fun getVehicle(db: Db, id: String) = byId(db, "vehicles", id)?.let(::vehicleOf)

suspend fun listAccounts(db: Db) = db.all("SELECT * FROM accounts WHERE deleted = 0 ORDER BY type, name").map(::accountOf)
suspend fun listCategories(db: Db) = db.all("SELECT * FROM categories WHERE deleted = 0 ORDER BY kind, name").map(::categoryOf)
suspend fun listInvestments(db: Db) = db.all("SELECT * FROM investments WHERE deleted = 0 ORDER BY type, name").map(::investmentOf)
suspend fun listVehicles(db: Db) = db.all("SELECT * FROM vehicles WHERE deleted = 0 ORDER BY created_at").map(::vehicleOf)

/** The vehicle this payee was last for, to offer on the next entry. Null for a new payee. */
suspend fun vehicleHint(db: Db, merchant: String): String? = if (merchant.isBlank()) null else db.first(
  """SELECT t.vehicle_id AS id FROM transactions t JOIN vehicles v ON v.id = t.vehicle_id AND v.deleted = 0
     WHERE t.deleted = 0 AND lower(t.merchant) = lower(?) ORDER BY t.date DESC LIMIT 1""",
  listOf(merchant.trim()),
)?.str("id")

suspend fun listInvestmentEntries(db: Db, investmentId: String) =
  db.all("SELECT * FROM investment_entries WHERE deleted = 0 AND investment_id = ? ORDER BY date DESC", listOf(investmentId)).map(::investmentEntryOf)

private const val TAGS_JSON = "json_each(CASE WHEN json_valid(t.tags) THEN t.tags ELSE '[]' END)"

/** SQL condition: transaction `t` carries the tag bound to `?` (any case). */
private const val HAS_TAG = "EXISTS (SELECT 1 FROM $TAGS_JSON WHERE lower(value) = lower(?))"

data class TagTotal(val tag: String, val count: Int, val spent: Double, val earned: Double, val first: Long, val last: Long)

/** Every tag in use with its totals, most recently used first. Transfers count toward `count` only. */
suspend fun tagTotals(db: Db) = db.all(
  """SELECT MIN(j.value) AS tag, COUNT(*) AS count,
            COALESCE(SUM(CASE WHEN t.type = 'expense' THEN t.amount END), 0) AS spent,
            COALESCE(SUM(CASE WHEN t.type = 'income' THEN t.amount END), 0) AS earned,
            MIN(t.date) AS first, MAX(t.date) AS last
     FROM transactions t, $TAGS_JSON j
     WHERE t.deleted = 0 AND t.tags IS NOT NULL
     GROUP BY lower(j.value) ORDER BY last DESC"""
).map { TagTotal(it.str("tag")!!, it.int("count")!!, it.dbl("spent")!!, it.dbl("earned")!!, it.long("first")!!, it.long("last")!!) }

private const val HINT_WINDOW = 3 * 86_400_000L

/**
 * Your own tags that fit an entry, best first. Score: 3 per past entry with the same merchant, 1 per entry
 * in the same category, and 2 per entry within 3 days, but only for a tag on 2+ entries in those days.
 */
suspend fun tagHints(db: Db, date: Long, categoryId: String? = null, merchant: String? = null, excludeId: String? = null): List<String> {
  val m = merchant?.trim()?.ifEmpty { null }
  return db.all(
    """SELECT MIN(j.value) AS tag,
              SUM(CASE WHEN ? IS NOT NULL AND lower(t.merchant) = lower(?) THEN 3 ELSE 0 END)
            + SUM(CASE WHEN t.category_id = ? THEN 1 ELSE 0 END)
            + (CASE WHEN SUM(ABS(t.date - ?) <= ?) >= 2 THEN 2 * SUM(ABS(t.date - ?) <= ?) ELSE 0 END) AS score,
              MAX(t.date) AS last
       FROM transactions t, $TAGS_JSON j
       WHERE t.deleted = 0 AND t.tags IS NOT NULL AND t.id != ?
       GROUP BY lower(j.value) HAVING score > 0 ORDER BY score DESC, last DESC LIMIT 6""",
    listOf(m, m, categoryId, date, HINT_WINDOW, date, HINT_WINDOW, excludeId ?: ""),
  ).map { it.str("tag")!! }
}

data class CategoryUse(val total: Double, val count: Int)

/** Money and entries per category between `from` and `to` (a month), for the category list. */
suspend fun categoryUse(db: Db, from: Long, to: Long): Map<String, CategoryUse> = db.all(
  """SELECT category_id AS id, SUM(amount) AS total, COUNT(*) AS n FROM transactions
     WHERE deleted = 0 AND type IN ('expense', 'income') AND category_id IS NOT NULL AND date >= ? AND date < ?
     GROUP BY category_id""",
  listOf(from, to),
).associate { it.str("id")!! to CategoryUse(it.dbl("total") ?: 0.0, it.int("n") ?: 0) }

data class CategoryTotal(val id: String?, val name: String, val color: String, val icon: String?, val total: Double)

/** Spending under one tag, split by category. */
suspend fun tagCategoryBreakdown(db: Db, tag: String) = db.all(
  """SELECT t.category_id AS id, COALESCE(c.name, 'Uncategorised') AS name, COALESCE(c.color, '#8E8E93') AS color, c.icon AS icon,
            SUM(t.amount) AS total
     FROM transactions t LEFT JOIN categories c ON c.id = t.category_id
     WHERE t.deleted = 0 AND t.type = 'expense' AND $HAS_TAG
     GROUP BY t.category_id ORDER BY total DESC""",
  listOf(tag),
).map { CategoryTotal(it.str("id"), it.str("name")!!, it.str("color")!!, it.str("icon"), it.dbl("total") ?: 0.0) }

/** Rename a tag on every transaction (merging into `to` if that tag exists), or remove it (`to` = null). */
suspend fun renameTag(db: Db, from: String, to: String?): Int {
  val rows = db.all("SELECT * FROM transactions t WHERE t.deleted = 0 AND $HAS_TAG", listOf(from)).map(::transactionOf)
  for (t in rows) save(db, t.copy(tags = tagsColumn(replaceTag(parseTags(t.tags), from, to))), silent = true)
  if (rows.isNotEmpty()) emitChange("transactions")
  return rows.size
}

/** A transaction with the names it shows. `txn` is the row itself. */
data class TxnRow(
  val txn: Transaction,
  val accountName: String?,
  val toAccountName: String?,
  val categoryName: String?,
  val categoryColor: String?,
  val categoryIcon: String?,
  /** The other side is an investment (money into / out of it, db/Investments.kt). */
  val isInvestment: Boolean,
) {
  val id get() = txn.id
  val type get() = txn.type
  val amount get() = txn.amount
  val date get() = txn.date
  val merchant get() = txn.merchant
  val note get() = txn.note
}

suspend fun listTransactions(
  db: Db, from: Long? = null, to: Long? = null, accountId: String? = null, search: String? = null, tag: String? = null, limit: Int = 500, vehicleId: String? = null,
): List<TxnRow> {
  val where = mutableListOf("t.deleted = 0")
  val params = mutableListOf<Any?>()
  if (from != null) { where += "t.date >= ?"; params += from }
  if (to != null) { where += "t.date < ?"; params += to }
  if (!accountId.isNullOrEmpty()) { where += "(t.account_id = ? OR t.to_account_id = ?)"; params += accountId; params += accountId }
  if (!search.isNullOrEmpty()) {
    where += "(t.merchant LIKE ? OR t.note LIKE ? OR c.name LIKE ? OR t.tags LIKE ? OR t.via LIKE ?)"
    repeat(5) { params += "%$search%" }
  }
  if (!tag.isNullOrEmpty()) { where += HAS_TAG; params += tag }
  if (!vehicleId.isNullOrEmpty()) { where += "t.vehicle_id = ?"; params += vehicleId }
  params += limit
  return db.all(
    """SELECT t.*, COALESCE(a.name, ia.name) AS account_name, COALESCE(ta.name, ita.name) AS to_account_name,
              c.name AS category_name, c.color AS category_color, c.icon AS category_icon,
              (ia.id IS NOT NULL OR ita.id IS NOT NULL) AS is_investment
       FROM transactions t
       LEFT JOIN accounts a ON a.id = t.account_id
       LEFT JOIN accounts ta ON ta.id = t.to_account_id
       LEFT JOIN investments ia ON ia.id = t.account_id
       LEFT JOIN investments ita ON ita.id = t.to_account_id
       LEFT JOIN categories c ON c.id = t.category_id
       WHERE ${where.joinToString(" AND ")}
       ORDER BY t.date DESC LIMIT ?""",
    params,
  ).map {
    TxnRow(transactionOf(it), it.str("account_name"), it.str("to_account_name"), it.str("category_name"), it.str("category_color"), it.str("category_icon"), it.int("is_investment") == 1)
  }
}

/**
 * Balance per account id. Assets: opening + in − out. Liabilities: outstanding = opening + spends − payments.
 * A loan with an interest rate: each payment covers its interest first (lib/Loan.kt).
 * Entries before an account's opening date are already in its opening balance. `before`: as it stood then.
 */
suspend fun accountBalances(db: Db, before: Long = Long.MAX_VALUE): Map<String, Double> = db.all(
  """SELECT a.id, a.type, a.opening_balance, a.opening_date, a.interest_rate,
       COALESCE((SELECT SUM(CASE
          WHEN t.type = 'income' AND t.account_id = a.id THEN t.amount
          WHEN t.type = 'expense' AND t.account_id = a.id THEN -t.amount
          WHEN t.type = 'transfer' AND t.account_id = a.id THEN -t.amount
          WHEN t.type = 'transfer' AND t.to_account_id = a.id THEN t.amount
          ELSE 0 END)
        FROM transactions t WHERE t.deleted = 0 AND t.date < ? AND (a.opening_date IS NULL OR t.date >= a.opening_date)
          AND (t.account_id = a.id OR t.to_account_id = a.id)), 0) AS flow
     FROM accounts a WHERE a.deleted = 0""",
  listOf(before),
).associate {
  val rate = it.dbl("interest_rate") ?: 0.0
  val opening = it.dbl("opening_balance") ?: 0.0
  it.str("id")!! to if (it.str("type") == "loan" && rate > 0) loanOwed(opening, rate, loanMoves(db, it.str("id")!!, it.long("opening_date") ?: Long.MIN_VALUE, before))
  else balanceOf(it.str("type")!!, opening, it.dbl("flow") ?: 0.0)
}

private suspend fun loanMoves(db: Db, id: String, from: Long, before: Long) =
  db.all("SELECT * FROM transactions WHERE deleted = 0 AND (account_id = ? OR to_account_id = ?) AND date >= ? AND date < ? ORDER BY date", listOf(id, id, from, before))
    .map(::transactionOf).map { CashFlow(if (it.creditOn(id)) it.amount else -it.amount, it.date) }

/** Entries of an account from before `date`: the ones an opening date leaves out of its balance. */
suspend fun entriesBefore(db: Db, accountId: String, date: Long): Int =
  db.first("SELECT COUNT(*) AS n FROM transactions WHERE deleted = 0 AND date < ? AND (account_id = ? OR to_account_id = ?)", listOf(date, accountId, accountId))?.int("n") ?: 0

suspend fun getSetting(db: Db, key: String): String? = db.first("SELECT value FROM settings WHERE key = ?", listOf(key))?.str("value")

suspend fun setSetting(db: Db, key: String, value: String?) =
  db.run("INSERT INTO settings (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value", listOf(key, value))

/**
 * A new category from just a name. Names are unique per kind, ignoring case: an existing one is returned as
 * is, and a deleted one with the same name comes back rather than being created twice.
 */
suspend fun createCategory(db: Db, name: String, kind: String, icon: String? = null, color: String? = null): String {
  val n = name.trim().replace(Regex("\\s+"), " ")
  val all = db.all("SELECT * FROM categories WHERE kind = ? AND lower(name) = lower(?) ORDER BY deleted", listOf(kind, n)).map(::categoryOf)
  all.find { it.deleted == 0 }?.let { return it.id }
  all.firstOrNull()?.let { return save(db, it.copy(icon = icon ?: it.icon, color = color ?: it.color)) }
  val count = db.first("SELECT COUNT(*) AS n FROM categories WHERE deleted = 0")?.int("n") ?: 0
  return save(db, Category(id = newCategoryId(db, kind, n) ?: "", name = n, kind = kind, color = color ?: CATEGORY_COLORS[count % CATEGORY_COLORS.size], icon = icon))
}

/** Patch every live transaction matching `where` through save(), so each change is stamped and synced. */
suspend fun patchTransactions(db: Db, where: String, params: List<Any?>, patch: (Transaction) -> Transaction): Int {
  val rows = db.all("SELECT * FROM transactions WHERE deleted = 0 AND ($where)", params).map(::transactionOf)
  for (t in rows) save(db, patch(t), silent = true)
  if (rows.isNotEmpty()) emitChange("transactions")
  return rows.size
}
