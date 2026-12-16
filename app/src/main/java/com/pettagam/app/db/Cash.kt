package com.pettagam.app.db

/** Fixed id: two phones creating the default Cash account make the same row, so sync merges it. */
const val CASH_ACCOUNT_ID = "acc-cash"

/**
 * The user's Cash account, created if they have none. Null when the default was deleted on purpose and
 * `need` is false; only importing an ATM withdrawal (which needs somewhere to go) brings it back.
 */
suspend fun ensureCashAccount(db: Db, need: Boolean = true): String? {
  db.first("SELECT id FROM accounts WHERE type = 'cash' AND deleted = 0 ORDER BY id = ? DESC, created_at LIMIT 1", listOf(CASH_ACCOUNT_ID))
    ?.let { return it.str("id") }
  if (!need && db.first("SELECT 1 FROM accounts WHERE id = ?", listOf(CASH_ACCOUNT_ID)) != null) return null
  return save(db, Account(id = CASH_ACCOUNT_ID, type = "cash", name = "Cash"))
}
