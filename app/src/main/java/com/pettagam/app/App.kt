package com.pettagam.app

import android.app.Application
import android.content.Context
import com.pettagam.app.db.Db
import com.pettagam.app.db.migrate
import com.pettagam.app.security.restoreAppLock
import com.pettagam.app.theme.ThemePreference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class App : Application() {
  override fun onCreate() {
    super.onCreate()
    ctx = this
    ThemePreference.restore()
    restoreAppLock()
    db = Db.open(getDatabasePath("pettagam.db").also { it.parentFile?.mkdirs() }.path)
    // A backup or export handed to the share sheet when the process died: it holds financial data.
    scope.launch(Dispatchers.IO) { cacheDir.listFiles { f -> f.name.startsWith("pettagam-") || f.name == "bill.jpg" }?.forEach { it.delete() } }
    scope.launch {
      try {
        migrate(db)
        dbReady.complete(Unit)
      } catch (e: Throwable) {
        dbReady.completeExceptionally(e)
      }
    }
  }

  companion object {
    lateinit var ctx: Context
      private set
    lateinit var db: Db
      private set

    /** Work that must outlive the screen that started it (a save followed by router.back()). */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** Done once the schema is migrated. Anything that can run without MainActivity (receivers) awaits it first. */
    val dbReady = CompletableDeferred<Unit>()
  }
}
