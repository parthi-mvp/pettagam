package com.pettagam.app.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.pettagam.app.App
import com.pettagam.app.ai.ChatStore
import com.pettagam.app.ai.Report
import com.pettagam.app.ai.reportHtml
import com.pettagam.app.components.ReportView
import com.pettagam.app.lib.haptic
import com.pettagam.app.nav.Params
import com.pettagam.app.nav.StackOptions
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.Empty
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.toast
import kotlinx.coroutines.launch

/** A report from an AI chat, full page, with a PDF through the print screen. Params: chat, id. */
@Composable
fun AiReportScreen(p: Params) {
  val chat = p["chat"] ?: ""
  val id = p["id"] ?: ""
  var loaded by remember { mutableStateOf(false) }
  var report by remember { mutableStateOf<Report?>(null) }
  var busy by remember { mutableStateOf(false) }
  LaunchedEffect(chat, id) {
    report = ChatStore.load(chat)?.turns?.firstNotNullOfOrNull { t -> t.report?.takeIf { it.id == id } }
    loaded = true
  }
  val r = report

  StackOptions(
    headerRight = if (r == null) null else ({
      Button(
        "PDF", {
          busy = true
          App.scope.launch {
            try {
              printHtml(reportHtml(r), "pettagam-report")
              haptic.success()
            } catch (e: Exception) {
              haptic.error()
              toast.error("Couldn’t make the PDF", "Try again.")
            } finally {
              busy = false
            }
          }
        },
        size = ButtonSize.Sm, variant = ButtonVariant.Tinted, icon = "receipt", loading = busy,
      )
    }),
  )

  Screen {
    if (r != null) ReportView(r)
    else if (loaded) Empty("This report was deleted.")
  }
}
