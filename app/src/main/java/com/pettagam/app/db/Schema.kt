package com.pettagam.app.db

import com.pettagam.app.catalog.CATEGORY_CATALOG

private const val SYNC_COLS = """
  id TEXT PRIMARY KEY NOT NULL,
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL,
  deleted INTEGER NOT NULL DEFAULT 0"""

/**
 * Ordered migrations; index + 1 = schema version in PRAGMA user_version. The same steps as the Expo app's
 * src/db/schema.ts. To change the schema APPEND a step to both (never edit or reorder a shipped one); new
 * columns must allow NULL or have a DEFAULT.
 */
private val MIGRATIONS = listOf(
  """
  CREATE TABLE accounts ($SYNC_COLS,
    name TEXT NOT NULL,
    type TEXT NOT NULL,
    institution TEXT,
    last4 TEXT,
    card_last4 TEXT,
    network TEXT,
    opening_balance REAL NOT NULL DEFAULT 0,
    credit_limit REAL,
    billing_day INTEGER,
    notes TEXT
  );
  CREATE TABLE categories ($SYNC_COLS,
    name TEXT NOT NULL,
    kind TEXT NOT NULL,
    color TEXT NOT NULL,
    icon TEXT
  );
  CREATE TABLE transactions ($SYNC_COLS,
    account_id TEXT NOT NULL,
    to_account_id TEXT,
    type TEXT NOT NULL,
    amount REAL NOT NULL,
    category_id TEXT,
    date INTEGER NOT NULL,
    merchant TEXT,
    note TEXT,
    source TEXT NOT NULL DEFAULT 'manual',
    sms_hash TEXT,
    tags TEXT,
    via TEXT
  );
  CREATE INDEX idx_txn_date ON transactions(date);
  CREATE INDEX idx_txn_account ON transactions(account_id);
  CREATE INDEX idx_txn_to_account ON transactions(to_account_id);
  CREATE INDEX idx_txn_sms ON transactions(sms_hash);
  CREATE TABLE investments ($SYNC_COLS,
    type TEXT NOT NULL,
    name TEXT NOT NULL,
    institution TEXT,
    invested_amount REAL NOT NULL DEFAULT 0,
    current_value REAL NOT NULL DEFAULT 0,
    quantity REAL,
    interest_rate REAL,
    start_date INTEGER,
    maturity_date INTEGER,
    details TEXT,
    notes TEXT
  );
  CREATE TABLE investment_entries ($SYNC_COLS,
    investment_id TEXT NOT NULL,
    kind TEXT NOT NULL,
    date INTEGER NOT NULL,
    amount REAL NOT NULL,
    units REAL,
    note TEXT
  );
  CREATE INDEX idx_inv_entry ON investment_entries(investment_id);
  -- Monthly budgets: category_id null = the overall budget.
  CREATE TABLE budgets ($SYNC_COLS,
    category_id TEXT,
    amount REAL NOT NULL
  );
  -- Multi-device sync: the clock of each column's last write (src/sync/crdt.ts).
  CREATE TABLE field_clock (
    tbl TEXT NOT NULL,
    row_id TEXT NOT NULL,
    col TEXT NOT NULL,
    hlc TEXT NOT NULL,
    PRIMARY KEY (tbl, row_id, col)
  ) WITHOUT ROWID;
  CREATE INDEX idx_field_clock_hlc ON field_clock(hlc);
  -- Local-only key/value settings (not synced): sync state, SMS scan cursor, etc.
  CREATE TABLE settings (key TEXT PRIMARY KEY NOT NULL, value TEXT);
  """,
  """
  ALTER TABLE accounts ADD COLUMN due_day INTEGER;
  ALTER TABLE accounts ADD COLUMN interest_rate REAL;
  ALTER TABLE accounts ADD COLUMN emi REAL;
  CREATE TABLE goals ($SYNC_COLS,
    name TEXT NOT NULL,
    target REAL NOT NULL,
    target_date INTEGER,
    account_id TEXT,
    saved REAL NOT NULL DEFAULT 0,
    notes TEXT
  );
  """,
  """
  ALTER TABLE investment_entries ADD COLUMN account_id TEXT;
  ALTER TABLE investment_entries ADD COLUMN txn_id TEXT;
  """,
  "ALTER TABLE accounts ADD COLUMN opening_date INTEGER;",
  """
  CREATE TABLE vehicles ($SYNC_COLS,
    name TEXT NOT NULL,
    kind TEXT NOT NULL DEFAULT 'car',
    number TEXT,
    insurance_until INTEGER,
    puc_until INTEGER,
    service_on INTEGER,
    rc_until INTEGER,
    tax_until INTEGER,
    fastag_id TEXT,
    notes TEXT
  );
  ALTER TABLE transactions ADD COLUMN vehicle_id TEXT;
  """,
  """
  ALTER TABLE vehicles ADD COLUMN color TEXT;
  ALTER TABLE vehicles ADD COLUMN insurer TEXT;
  """,
  """
  ALTER TABLE vehicles ADD COLUMN third_party_until INTEGER;
  ALTER TABLE vehicles ADD COLUMN third_party_insurer TEXT;
  """,
)

/** Fixed ids so seeded categories are identical on every device and merge cleanly on sync. */
fun seedCategoryId(name: String) = "cat-" + name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')

/** Default categories, no field clocks, so any real edit wins. OR IGNORE keeps existing rows (even deleted). */
suspend fun seedCategories(db: Db) {
  val now = System.currentTimeMillis()
  for (c in CATEGORY_CATALOG) {
    db.run(
      "INSERT OR IGNORE INTO categories (id, created_at, updated_at, deleted, name, kind, color, icon) VALUES (?, ?, 0, 0, ?, ?, ?, ?)",
      listOf(seedCategoryId(c.name), now, c.name, c.kind, c.color, c.icon),
    )
  }
}

suspend fun migrate(db: Db) {
  db.all("PRAGMA journal_mode = WAL")
  db.run("PRAGMA foreign_keys = OFF")
  val before = db.first("PRAGMA user_version")?.int("user_version") ?: 0
  check(before <= MIGRATIONS.size) { "Database version $before is newer than this app (${MIGRATIONS.size})" }
  for (v in before until MIGRATIONS.size) {
    db.transaction { txn ->
      txn.exec(MIGRATIONS[v])
      txn.exec("PRAGMA user_version = ${v + 1}")
    }
  }
  // Updated to a version with new columns: read the other phones' snapshots again, once.
  if (before in 1 until MIGRATIONS.size) db.run("DELETE FROM settings WHERE key IN ('drive_applied', 'drive_listed_until')")
  db.transaction { seedCategories(it) }
}
