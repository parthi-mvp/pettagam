package com.pettagam.app.screens

import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pettagam.app.App
import com.pettagam.app.ai.financialYear
import com.pettagam.app.db.int
import com.pettagam.app.db.useLiveQuery
import com.pettagam.app.lib.calendarOf
import com.pettagam.app.lib.enIN
import com.pettagam.app.lib.haptic
import com.pettagam.app.lib.localTime
import com.pettagam.app.lib.monthRange
import com.pettagam.app.nav.Params
import com.pettagam.app.reports.exportRows
import com.pettagam.app.reports.statementHtml
import com.pettagam.app.reports.toCsv
import com.pettagam.app.sync.ActivityHost
import com.pettagam.app.sync.shareFile
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.Chips
import com.pettagam.app.ui.Choice
import com.pettagam.app.ui.FormSection
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Variant
import com.pettagam.app.ui.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume

private data class Range(val start: Long, val end: Long, val label: String)

/** A year ago this month (the "last FY" anchor). */
private fun lastYear(now: Long) = calendarOf(now).let { localTime(it.get(Calendar.YEAR) - 1, it.get(Calendar.MONTH), 1) }

/** period: "month" | "last-month" | "fy" | "last-fy" | "all" */
private fun range(p: String): Range {
  val now = System.currentTimeMillis()
  fun month(o: Int) = monthRange(o, now).let { Range(it.start, it.end, SimpleDateFormat("MMMM yyyy", Locale.ENGLISH).format(Date(it.start))) }
  return when (p) {
    "month" -> month(0)
    "last-month" -> month(-1)
    "fy" -> financialYear(now).let { Range(it.start, it.end, it.label) }
    "last-fy" -> financialYear(lastYear(now)).let { Range(it.start, it.end, it.label) }
    else -> Range(0, now + 86_400_000L, "All entries")
  }
}

private fun periods() = listOf(
  Choice("month", "This month"),
  Choice("last-month", "Last month"),
  Choice("fy", financialYear().label),
  Choice("last-fy", financialYear(lastYear(System.currentTimeMillis())).label),
  Choice("all", "Everything"),
)

private fun slug(s: String) = s.lowercase().replace(Regex("[^a-z0-9]+"), "-").replace(Regex("(^-|-$)"), "")

/**
 * The statement through the system print screen (Save as PDF, or a printer). An offscreen WebView
 * renders the HTML; the print adapter keeps it alive until the job is done.
 */
internal suspend fun printHtml(html: String, name: String) = withContext(Dispatchers.Main) {
  val activity = ActivityHost.activity ?: throw IllegalStateException("No activity")
  val web = WebView(activity)
  suspendCancellableCoroutine { cont ->
    web.webViewClient = object : WebViewClient() {
      override fun onPageFinished(view: WebView, url: String?) {
        if (cont.isActive) cont.resume(Unit)
      }
    }
    web.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
  }
  activity.getSystemService(PrintManager::class.java)
    .print(name, web.createPrintDocumentAdapter(name), PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.NA_LETTER).build())
}

@Composable
fun ExportScreen(p: Params) {
  var period by rememberSaveable { mutableStateOf("month") }
  var busy by remember { mutableStateOf<String?>(null) }
  val r = range(period)
  val count = useLiveQuery(listOf("transactions"), r.start, r.end) { d ->
    d.first("SELECT COUNT(*) AS n FROM transactions WHERE deleted = 0 AND date >= ? AND date < ?", listOf(r.start, r.end))?.int("n") ?: 0
  }.data

  fun make(kind: String) {
    busy = kind
    App.scope.launch {
      try {
        val rows = exportRows(App.db, r.start, r.end)
        val name = "pettagam-${slug(r.label)}"
        if (kind == "csv") {
          val file = File(App.ctx.cacheDir, "$name.csv")
          withContext(Dispatchers.IO) {
            if (file.exists()) file.delete()
            file.writeText("﻿" + toCsv(rows)) // BOM: Excel then reads ₹ and Tamil text correctly
          }
          shareFile(file, "text/csv", "Share CSV")
        } else {
          printHtml(statementHtml(rows, r.label), name)
        }
        haptic.success()
      } catch (e: Exception) {
        haptic.error()
        toast.error("Couldn’t make the file", "Try again. If it keeps failing, try a shorter period.")
      } finally {
        busy = null
      }
    }
  }

  Screen {
    FormSection("Period", card = true) {
      Chips(remember { periods() }, period, { period = it })
      Text(if (count == null) " " else "${enIN(count.toDouble())} ${if (count == 1) "entry" else "entries"}", variant = Variant.Small, tabular = true)
    }
    FormSection("Format", card = true) {
      Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        Button(if (busy == "pdf") "Making PDF…" else "PDF statement", { make("pdf") }, fullWidth = true, enabled = busy == null && (count ?: 0) > 0)
        Text("Totals, spending by category and every entry. Ready to print or send to your CA.", variant = Variant.Caption)
      }
      Column(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.spacedBy(8.dp)) {
        Button(
          if (busy == "csv") "Making CSV…" else "CSV for Excel or Sheets", { make("csv") },
          variant = ButtonVariant.Secondary, fullWidth = true, enabled = busy == null && (count ?: 0) > 0,
        )
        Text("One row per entry: date, type, amount, account, category, merchant, note, tags.", variant = Variant.Caption)
      }
    }
    Text("The file goes only where you send it. Pettagam keeps no copy.", variant = Variant.Caption)
  }
}
