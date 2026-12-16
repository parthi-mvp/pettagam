package com.pettagam.app.ui

import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.pettagam.app.components.Icon
import com.pettagam.app.lib.haptic
import com.pettagam.app.theme.EASE_OUT
import com.pettagam.app.theme.theme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Stable
class SheetRef {
  var visible by mutableStateOf(false)
    internal set
  internal var closing by mutableStateOf(false)
  fun present() { closing = false; visible = true }
  fun dismiss() { if (visible) closing = true }
}

@Composable
fun rememberSheetRef() = remember { SheetRef() }

/**
 * Bottom sheet. Put it anywhere in the screen; nothing is composed while closed. `scrollable` = the content
 * scrolls (opens at 60%, drags to full). `footer` is pinned above the keyboard. For a LazyColumn inside, pass
 * scrollable = false and full = true and size the list yourself. `height` = open at that fraction of the screen (0.7 = 70%).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(
  ref: SheetRef, title: String? = null, subtitle: String? = null, scrollable: Boolean = false, full: Boolean = !scrollable, dismissible: Boolean = true,
  footer: (@Composable ColumnScope.() -> Unit)? = null, onDismiss: () -> Unit = {}, onPresent: () -> Unit = {}, height: Float? = null, content: @Composable ColumnScope.() -> Unit,
) {
  if (!ref.visible) return
  val tall = (LocalConfiguration.current.screenHeightDp * (height ?: 0f)).dp
  val state = rememberModalBottomSheetState(skipPartiallyExpanded = full || height != null, confirmValueChange = { dismissible || it != androidx.compose.material3.SheetValue.Hidden })
  val gone = { ref.visible = false; ref.closing = false; onDismiss() }
  LaunchedEffect(Unit) { onPresent() }
  LaunchedEffect(ref.closing) { if (ref.closing) { state.hide(); gone() } }
  ModalBottomSheet(
    onDismissRequest = gone, sheetState = state, containerColor = theme.sheet, contentColor = theme.fg, scrimColor = theme.scrim,
    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    dragHandle = { Box(Modifier.padding(top = 10.dp).size(36.dp, 4.dp).background(theme.lineStrong, CircleShape)) },
  ) {
    Column(Modifier.fillMaxWidth().let { if (height != null) it.height(tall) else it }.imePadding()) {
      if (title != null || subtitle != null) Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 8.dp), Arrangement.spacedBy(2.dp)) {
        if (title != null) Text(title, Modifier.semantics { heading() }, Variant.Heading, size = Size.Xl3, letterSpacing = -0.3)
        if (subtitle != null) Text(subtitle, variant = Variant.Small)
      }
      Column(
        Modifier.weight(1f, fill = false).fillMaxWidth().let { if (scrollable) it.verticalScroll(rememberScrollState()) else it }
          .padding(start = 20.dp, end = 20.dp, top = if (title == null && subtitle == null) 14.dp else 0.dp, bottom = if (footer != null) 12.dp else 24.dp),
        Arrangement.spacedBy(12.dp), content = content,
      )
      if (footer != null) {
        Divider()
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), content = footer)
      }
    }
  }
}

// ---- Dialog ----

/** style: "default" | "cancel" | "destructive" */
class DialogButton(val text: String, val style: String = "default", val onPress: () -> Unit = {})
private class DialogRequest(val title: String, val message: String?, val buttons: List<DialogButton>)

private val dialogs = mutableStateListOf<DialogRequest>()

/** The app's own alert / confirm, callable from anywhere. No buttons = a single OK. A second one waits its turn. */
fun dialog(title: String, message: String? = null, buttons: List<DialogButton> = listOf(DialogButton("OK"))) {
  dialogs += DialogRequest(title, message, buttons)
}

@Composable
fun DialogHost() {
  val shown = dialogs.firstOrNull() ?: return
  val p = remember(shown) { Animatable(0f) }
  val scope = rememberCoroutineScope()
  var closing by remember(shown) { mutableStateOf(false) }
  LaunchedEffect(shown) {
    if (shown.buttons.any { it.style == "destructive" }) haptic.warning()
    p.animateTo(1f, tween(200, easing = EASE_OUT))
  }
  fun close(b: DialogButton) {
    if (closing) return
    closing = true
    scope.launch {
      p.animateTo(0f, tween(140, easing = EASE_OUT))
      com.pettagam.app.App.scope.launch { b.onPress() }
      dialogs.remove(shown)
    }
  }
  val dismiss = { (shown.buttons.find { it.style == "cancel" } ?: shown.buttons.singleOrNull())?.let { close(it) } }
  Dialog({ dismiss() }, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    (androidx.compose.ui.platform.LocalView.current.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window?.setDimAmount(0f)
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = p.value }.background(Color.Black.copy(alpha = 0.5f)).tap("Close") { dismiss() }, Alignment.Center) {
      val shape = RoundedCornerShape(24.dp)
      Column(
        Modifier.padding(horizontal = 32.dp).widthIn(max = 360.dp).fillMaxWidth().graphicsLayer { val s = 0.96f + 0.04f * p.value; scaleX = s; scaleY = s }
          .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } }
          .clip(shape).background(if (theme.dark) theme.raised else theme.surface).border(1.dp, theme.line, shape).padding(24.dp),
        Arrangement.spacedBy(20.dp),
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(shown.title, Modifier.semantics { heading() }, Variant.Heading, px = 19)
          if (!shown.message.isNullOrEmpty()) Text(shown.message, variant = Variant.Muted)
        }
        val ordered = shown.buttons.sortedBy { if (it.style == "cancel") 0 else 1 }
        @Composable
        fun button(b: DialogButton, m: Modifier) {
          val (bg, ink) = when (b.style) { "cancel" -> theme.fill to theme.fg; "destructive" -> theme.danger to Color.White; else -> theme.primary to theme.onPrimary }
          Box(m.pressable { close(b) }.clip(RadiusButton).background(bg).fillMaxWidth().height(48.dp).padding(horizontal = 16.dp), Alignment.Center) {
            Text(b.text, weight = 600, size = Size.Lg, color = ink, maxLines = 1)
          }
        }
        if (ordered.size == 2 && ordered.all { it.text.length <= 14 }) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { ordered.forEach { button(it, Modifier.weight(1f)) } }
        else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { ordered.forEach { button(it, Modifier) } }
      }
    }
  }
}

// ---- Toast ----

class ToastAction(val label: String, val onPress: () -> Unit)
private class ToastItem(val kind: String, val title: String, val description: String?, val action: ToastAction?, val ms: Long)

/** Confirms something happened, or a failure the user can't fix inline. Never for form validation. Callable from anywhere. */
@Suppress("ClassName")
object toast {
  internal var current by mutableStateOf<Any?>(null)
  private fun show(kind: String, title: String, description: String?, action: ToastAction?, ms: Long) { current = ToastItem(kind, title, description, action, ms) }
  fun success(title: String, description: String? = null, action: ToastAction? = null, ms: Long = 4000) = show("success", title, description, action, ms)
  fun error(title: String, description: String? = null, action: ToastAction? = null, ms: Long = 4000) = show("error", title, description, action, ms)
  fun info(title: String, description: String? = null, action: ToastAction? = null, ms: Long = 4000) = show("info", title, description, action, ms)
  fun warning(title: String, description: String? = null, action: ToastAction? = null, ms: Long = 4000) = show("warning", title, description, action, ms)
}

@Composable
fun AppToaster() {
  val c = theme
  var last by remember { mutableStateOf<ToastItem?>(null) }
  val item = toast.current as ToastItem?
  if (item != null) last = item
  LaunchedEffect(item) { if (item != null) { delay(item.ms); if (toast.current === item) toast.current = null } }
  Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
    AnimatedVisibility(
      item != null, Modifier.statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
      enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut(),
    ) {
      val t = last ?: return@AnimatedVisibility
      val (tint, icon) = when (t.kind) { "success" -> c.success to "check"; "error" -> c.danger to "close"; "warning" -> c.warning to "alert"; else -> c.primary to "info" }
      val shape = RoundedCornerShape(18.dp)
      Row(
        Modifier.widthIn(max = 480.dp).fillMaxWidth().pointerInput(Unit) { detectVerticalDragGestures { _, dy -> if (dy < -6) toast.current = null } }
          .semantics { liveRegion = LiveRegionMode.Polite }.shadowFloat(shape).clip(shape).background(c.raised).border(1.dp, tint.copy(alpha = 0.33f), shape).padding(horizontal = 14.dp, vertical = 12.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
      ) {
        Box(Modifier.size(24.dp).background(tint, CircleShape), Alignment.Center) { Icon(icon, 14, if (c.dark) Color(0xFF0B1413) else Color.White, 2.8f) }
        Column(Modifier.weight(1f)) {
          Text(t.title, weight = 500, px = 14, line = 20)
          if (t.description != null) Text(t.description, px = 13, line = 18, tone = Tone.Muted)
        }
        if (t.action != null) Box(
          Modifier.pressable { toast.current = null; t.action.onPress() }.clip(RadiusChip).background(c.primary.copy(alpha = 0.12f)).height(30.dp).padding(horizontal = 12.dp), Alignment.Center,
        ) { Text(t.action.label, weight = 600, px = 13, tone = Tone.Primary) }
      }
    }
  }
}
