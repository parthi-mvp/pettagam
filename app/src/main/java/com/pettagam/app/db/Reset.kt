package com.pettagam.app.db

/** What an account's entries are, before they're cleared. `others`: the accounts its transfers also touch. */
class AccountEntries(val own: List<String>, val transfers: List<String>, val others: List<String>)

suspend fun accountEntries(db: Db, accountId: String): AccountEntries {
  val names = listAccounts(db).associate { it.id to it.name }
  val (moves, own) = db.all("SELECT * FROM transactions WHERE deleted = 0 AND (account_id = ? OR to_account_id = ?)", listOf(accountId, accountId)).map(::transactionOf).partition { it.type == "transfer" }
  return AccountEntries(own.map { it.id }, moves.map { it.id }, moves.mapNotNull { names[if (it.accountId == accountId) it.toAccountId else it.accountId] }.distinct())
}

/** Deletes entries together, or brings them back. All or none, and other phones follow at the next sync. */
private suspend fun setDeleted(txn: Db, ids: List<String>, deleted: Int) {
  if (ids.isEmpty()) return
  val clock = nextClock(txn)
  val now = System.currentTimeMillis()
  for (id in ids) {
    txn.run("UPDATE transactions SET deleted = ?, updated_at = ? WHERE id = ?", listOf(deleted, now, id))
    stampFields(txn, "transactions", id, listOf("deleted"), clock)
  }
}

/** Clears these entries of an account and starts it again from `opening`, as of `date`. Returns how to undo it. */
suspend fun resetAccount(db: Db, accountId: String, ids: List<String>, opening: Double, date: Long?): suspend () -> Unit {
  val before = getAccount(db, accountId)
  suspend fun write(deleted: Int, balance: Double, since: Long?) {
    db.transaction { txn ->
      setDeleted(txn, ids, deleted)
      txn.run("UPDATE accounts SET opening_balance = ?, opening_date = ?, updated_at = ? WHERE id = ?", listOf(balance, since, System.currentTimeMillis(), accountId))
      stampFields(txn, "accounts", accountId, listOf("opening_balance", "opening_date"), nextClock(txn))
    }
    emitChange("transactions")
    emitChange("accounts")
  }
  write(1, opening, date)
  return { write(0, before?.openingBalance ?: opening, before?.openingDate) }
}
