package com.pettagam.app.quickadd

// The card that pops up over other apps when a bank SMS arrives (sms/QuickAddActivity).

import com.pettagam.app.components.AlertEditor
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import com.pettagam.app.App
import com.pettagam.app.ai.aiReady
import com.pettagam.app.components.Icon
import com.pettagam.app.db.Account
import com.pettagam.app.db.Category
import com.pettagam.app.db.listAccounts
import com.pettagam.app.db.listCategories
import com.pettagam.app.lib.haptic
import com.pettagam.app.lib.money
import com.pettagam.app.sms.RawSms
import com.pettagam.app.sms.SmsCandidate
import com.pettagam.app.sms.buildCandidates
import com.pettagam.app.sms.closeQuickAdd
import com.pettagam.app.sms.collapse
import com.pettagam.app.sms.importCandidates
import com.pettagam.app.sms.jsTrim
import com.pettagam.app.sms.readInbox
import com.pettagam.app.sms.smsHash
import com.pettagam.app.sms.timeLabel
import com.pettagam.app.sync.syncNow
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.Divider
import com.pettagam.app.ui.IconTile
import com.pettagam.app.ui.Size
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.tap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The broadcast's timestamp isn't the one the inbox stores, and the duplicate check hashes the
 * date: use the inbox copy when the SMS app has saved it, so a later SMS import skips this one.
 */
private suspend fun inboxCopy(sms: RawSms): RawSms {
  return try {
    fun flat(s: String) = jsTrim(collapse(s))
    val recent = readInbox(sms.date - 15 * 60_000, 40)
    recent.find { it.address == sms.address && flat(it.body) == flat(sms.body) } ?: sms
  } catch (e: CancellationException) {
    throw e
  } catch (e: Exception) {
    sms // no READ_SMS: keep the broadcast copy
  }
}

@Composable
fun QuickAddCard(address: String, body: String, date: Long) {
  var item by remember { mutableStateOf<SmsCandidate?>(null) }
  var loaded by remember { mutableStateOf(false) }
  var accounts by remember { mutableStateOf<List<Account>>(emptyList()) }
  var categories by remember { mutableStateOf<List<Category>>(emptyList()) }
  var busy by remember { mutableStateOf(false) }
  var saved by remember { mutableStateOf(false) }
  var failed by remember { mutableStateOf(false) }
  val ai = aiReady()
  val scope = rememberCoroutineScope()
  val db = App.db

  LaunchedEffect(address, body, date) {
    try {
      accounts = listAccounts(db)
      categories = listCategories(db)
      val sms = inboxCopy(RawSms(address = address, body = body, date = date))
      // null: not a transaction after all, or already imported. Nothing to show.
      item = buildCandidates(db, listOf(sms)).firstOrNull()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      item = null
    }
    loaded = true
  }

  LaunchedEffect(loaded, item) { if (loaded && item == null) closeQuickAdd() }

  BackHandler { closeQuickAdd() }

  fun update(patch: (SmsCandidate) -> SmsCandidate) { item = item?.let(patch) }

  fun save() {
    val it = item ?: return
    if (it.accountId == null || busy) return
    busy = true
    scope.launch {
      try {
        // Re-check the inbox: the SMS app may have saved its copy only after the card opened.
        val sms = inboxCopy(it.sms)
        val hash = if (sms === it.sms) it.hash else smsHash(sms)
        // Already here: an import brought it in while this was open.
        if (db.first("SELECT 1 FROM transactions WHERE deleted = 0 AND sms_hash = ?", listOf(hash)) == null) {
          if (importCandidates(db, listOf(it.copy(sms = it.sms.copy(id = sms.id), hash = hash, selected = true))) == 0) throw Exception("The account is gone")
        }
        haptic.success()
        saved = true
        // Back up now if Drive is connected (a no-op otherwise); offline, it goes up next time.
        App.scope.launch { runCatching { syncNow(App.db) } }
        delay(700)
        closeQuickAdd()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        haptic.error()
        failed = true
        busy = false
      }
    }
  }

  val c = item ?: return
  val income = c.type == "income" && !c.atm
  val time = timeLabel(c.sms.date)
  val shown = remember { MutableTransitionState(false).apply { targetState = true } }
  val maxH = (LocalConfiguration.current.screenHeightDp * 0.88f).dp

  Box(Modifier.fillMaxSize(), Alignment.BottomCenter) {
    // Dimmed backdrop: tap outside the card to dismiss.
    AnimatedVisibility(shown, Modifier.fillMaxSize(), enter = fadeIn(tween(180))) {
      Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).tap("Ignore this SMS") { closeQuickAdd() })
    }

    AnimatedVisibility(shown, Modifier.imePadding(), enter = slideInVertically(tween(260)) { it }) {
      Column(
        Modifier.fillMaxWidth().heightIn(max = maxH).background(theme.sheet, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
          .windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = 12.dp),
      ) {
        if (saved) {
          Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 40.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
            Box(Modifier.size(56.dp).background(theme.successSoft, CircleShape), Alignment.Center) { Icon("check", 28, theme.success, 2.6f) }
            Text("Saved", variant = Variant.Heading, size = Size.Xl2)
            Text("${if (income) "+" else "−"}${money(c.amount, true)}${if (c.merchant != null) " · ${c.merchant}" else ""}", variant = Variant.Small)
          }
          return@Column
        }

        // Header
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
          IconTile("sms", "brass", size = 40)
          Column(Modifier.weight(1f)) {
            Text("New bank SMS", weight = 600, size = Size.Lg)
            Text("$address · $time", variant = Variant.Small, maxLines = 1)
          }
          Box(Modifier.tap("Close") { closeQuickAdd() }.size(36.dp).background(theme.fill, CircleShape), Alignment.Center) {
            Icon("plus", 18, theme.fgMuted, 2.4f, Modifier.rotate(45f))
          }
        }

        Column(
          Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 12.dp),
          Arrangement.spacedBy(16.dp),
        ) {
          AlertEditor(
            c, accounts, categories, ::update, { id -> update { it.copy(accountId = id) } }, ai,
            onCategoryCreated = { scope.launch { categories = listCategories(db) } }, // this card's list isn't live
          )
        }

        // Actions
        Divider()
        if (failed) Text("Couldn’t save it. Try again.", Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp), Variant.Small, tone = Tone.Danger)
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp), Arrangement.spacedBy(8.dp)) {
          Button("Ignore", { closeQuickAdd() }, Modifier.weight(1f), variant = ButtonVariant.Secondary, size = ButtonSize.Lg)
          Button(
            if (c.accountId != null) "Save" else "Pick an account", { save() }, Modifier.weight(2f),
            size = ButtonSize.Lg, icon = "check", loading = busy, enabled = c.accountId != null,
          )
        }
      }
    }
  }
}
