package com.pettagam.app.db

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** A result row: column → Long, Double, String or null. */
typealias Row = Map<String, Any?>

fun Row.str(c: String): String? = this[c]?.toString()
fun Row.long(c: String): Long? = (this[c] as? Number)?.toLong()
fun Row.int(c: String): Int? = (this[c] as? Number)?.toInt()
fun Row.dbl(c: String): Double? = (this[c] as? Number)?.toDouble()

/**
 * One SQLite connection behind a lock. The bundled SQLite (not the phone's) so JSON and upserts work the
 * same on every Android version. Inside `transaction { txn -> }` use `txn`, never the outer Db: the lock is held.
 */
class Db private constructor(private val conn: SQLiteConnection, private val lock: Mutex?) {
  private suspend fun <T> use(block: () -> T): T = withContext(Dispatchers.IO) {
    if (lock == null) block() else lock.withLock { block() }
  }

  private fun SQLiteStatement.bindAll(params: List<Any?>) = params.forEachIndexed { i, v ->
    when (v) {
      null -> bindNull(i + 1)
      is String -> bindText(i + 1, v)
      is Boolean -> bindLong(i + 1, if (v) 1 else 0)
      is Double -> bindDouble(i + 1, v)
      is Float -> bindDouble(i + 1, v.toDouble())
      is Number -> bindLong(i + 1, v.toLong())
      else -> error("Can't bind ${v::class}")
    }
  }

  suspend fun all(sql: String, params: List<Any?> = emptyList()): List<Row> = use {
    conn.prepare(sql).use { st ->
      st.bindAll(params)
      val names = st.getColumnNames()
      buildList {
        while (st.step()) {
          add(
            names.indices.associate { i ->
              names[i] to when (st.getColumnType(i)) {
                androidx.sqlite.SQLITE_DATA_INTEGER -> st.getLong(i)
                androidx.sqlite.SQLITE_DATA_FLOAT -> st.getDouble(i)
                androidx.sqlite.SQLITE_DATA_NULL -> null
                else -> st.getText(i)
              }
            }
          )
        }
      }
    }
  }

  suspend fun first(sql: String, params: List<Any?> = emptyList()): Row? = all(sql, params).firstOrNull()

  suspend fun run(sql: String, params: List<Any?> = emptyList()) {
    use { conn.prepare(sql).use { st -> st.bindAll(params); st.step() } }
  }

  /** Several statements with no parameters. */
  suspend fun exec(sql: String) = use { statements(sql).forEach { conn.execSQL(it) } }

  private fun statements(sql: String) =
    sql.lines().filterNot { it.trim().startsWith("--") }.joinToString("\n").split(";").map { it.trim() }.filter { it.isNotEmpty() }

  suspend fun <T> transaction(block: suspend (Db) -> T): T {
    if (lock == null) return block(this) // already inside one
    return withContext(Dispatchers.IO) {
      lock.withLock {
        val txn = Db(conn, null)
        conn.execSQL("BEGIN IMMEDIATE")
        try {
          val r = block(txn)
          conn.execSQL("COMMIT")
          r
        } catch (e: Throwable) {
          withContext(NonCancellable) { runCatching { conn.execSQL("ROLLBACK") } }
          throw e
        }
      }
    }
  }

  companion object {
    fun open(path: String) = Db(BundledSQLiteDriver().open(path), Mutex())
  }
}
