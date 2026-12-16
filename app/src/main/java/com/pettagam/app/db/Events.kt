package com.pettagam.app.db

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.pettagam.app.App
import kotlinx.coroutines.CancellationException
import java.util.concurrent.CopyOnWriteArraySet

private val listeners = CopyOnWriteArraySet<(String) -> Unit>()

/** Subscribe to data changes. Returns the unsubscribe function. May be called from any thread. */
fun onDataChange(l: (String) -> Unit): () -> Unit {
  listeners.add(l)
  return { listeners.remove(l) }
}

/** Tell screens that data changed so live queries re-run. Use "*" after a sync. */
fun emitChange(table: String) = listeners.forEach { it(table) }

@Stable
class LiveQuery<T> {
  var data by mutableStateOf<T?>(null)
    internal set
  internal var tick by mutableIntStateOf(0)
  fun reload() { tick++ }
}

/** Last results of the tabs' queries, so coming back to one shows its figures at once instead of counting up from zero. */
private val kept = object : LinkedHashMap<String, Any?>(32, 0.75f, true) {
  override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Any?>) = size > 40
}

/**
 * Re-runs `query` when any of `tables` change, or `deps` do. `data` is null until the first result. `keep`: a name
 * unique to this query; its last result is shown straight away next time, then refreshed. Only for read-only
 * screens: a form must never be filled from a stale row.
 */
@Composable
fun <T> useLiveQuery(tables: List<String>, vararg deps: Any?, keep: String? = null, query: suspend (Db) -> T): LiveQuery<T> {
  val name = keep?.let { "$it ${deps.joinToString("|")}" }
  @Suppress("UNCHECKED_CAST")
  val q = remember { LiveQuery<T>().apply { if (name != null) data = kept[name] as T? } }
  DisposableEffect(tables) {
    val off = onDataChange { if (it == "*" || it in tables) androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot { q.tick++ } }
    onDispose { off() }
  }
  LaunchedEffect(q.tick, *deps) {
    try {
      App.dbReady.await()
      q.data = query(App.db).also { if (name != null) kept[name] = it }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w("db", "query failed", e)
    }
  }
  return q
}
