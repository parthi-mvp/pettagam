package com.pettagam.app.components

import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.pettagam.app.ai.aiReady
import com.pettagam.app.lib.haptic
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.Button
import com.pettagam.app.ui.ButtonSize
import com.pettagam.app.ui.ButtonVariant
import com.pettagam.app.ui.Card
import com.pettagam.app.ui.CardVariant
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Tone
import com.pettagam.app.ui.Variant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** A button that asks the AI for a short written take, shown in a brass card. Hidden when AI is off. */
@Composable
fun AiNote(label: String, run: suspend () -> String) {
  var text by remember { mutableStateOf<String?>(null) }
  var error by remember { mutableStateOf<String?>(null) }
  var busy by remember { mutableStateOf(false) }
  val scope = rememberCoroutineScope()
  if (!aiReady()) return

  val go: () -> Unit = {
    scope.launch {
      busy = true
      error = null
      try {
        text = run().trim()
        haptic.success()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        haptic.error()
        error = e.message ?: e.toString()
      } finally {
        busy = false
      }
    }
  }

  val shown = text?.takeIf { it.isNotEmpty() }
  if (shown == null && error == null) { // nothing to hold yet: just the button, no box round it
    Button(label, go, variant = ButtonVariant.Tinted, icon = "ms:auto_awesome", loading = busy, fullWidth = true)
    return
  }
  Card(variant = if (shown != null) CardVariant.Brass else CardVariant.Surface, gap = 8.dp) {
    shown?.let {
      Text("AI summary", variant = Variant.Eyebrow, tone = Tone.Brass)
      SelectionContainer { Text(it, variant = Variant.Muted, weight = 400, color = theme.brassDeep) }
    }
    error?.takeIf { it.isNotEmpty() }?.let { Text(it, variant = Variant.Small, tone = Tone.Danger) }
    Button(if (shown != null) "Ask again" else label, go, size = ButtonSize.Sm, variant = ButtonVariant.Tinted, icon = "ms:auto_awesome", loading = busy, fullWidth = true)
  }
}
