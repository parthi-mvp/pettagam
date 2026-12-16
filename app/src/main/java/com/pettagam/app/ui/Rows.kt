package com.pettagam.app.ui

import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.border
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.pettagam.app.components.Icon
import com.pettagam.app.lib.dateLabel
import com.pettagam.app.lib.parseDate
import com.pettagam.app.lib.toInputDate
import com.pettagam.app.theme.FontFigures
import com.pettagam.app.theme.theme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest

/**
 * While something inside has the focus, scrolls all of it (label, box and hint, with a little air) clear of the
 * keyboard and the Save bar. On its own a text field only brings its cursor into view, which leaves the box cut off.
 */
@OptIn(ExperimentalLayoutApi::class)
fun Modifier.keepInView(): Modifier = composed {
  val asker = remember { BringIntoViewRequester() }
  var focused by remember { mutableStateOf(false) }
  var size by remember { mutableStateOf(IntSize.Zero) }
  val density = LocalDensity.current
  if (focused) {
    val ime = WindowInsets.ime
    val target = WindowInsets.imeAnimationTarget.getBottom(density)
    LaunchedEffect(target, size) {
      val air = with(density) { 20.dp.toPx() }
      // Where the keyboard will end is known as it starts, so scroll for that at once, and again at each step it
      // takes: a field near the end of the page can only move as the keyboard makes the room.
      // Latest only: a step's scroll left running would overshoot once the page is shorter.
      snapshotFlow { ime.getBottom(density) }.collectLatest { now ->
        try {
          asker.bringIntoView(Rect(0f, -air, size.width.toFloat(), size.height + air + (target - now).coerceAtLeast(0)))
        } catch (e: CancellationException) {
          currentCoroutineContext().ensureActive() // the page was at its end: wait for the next step
        }
      }
    }
  }
  bringIntoViewRequester(asker).onSizeChanged { size = it }.onFocusChanged { focused = it.hasFocus }
}

/** A block of [FormRow]s: a small heading, the rows on one flat panel, and a note under it. */
@Composable
fun FormPanel(title: String? = null, note: String? = null, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().padding(top = 10.dp), Arrangement.spacedBy(8.dp)) {
  if (title != null) GroupLabel(title)
  // Tighter corners than the cards on the tabs: a form is a stack of these, and round ones look soft there.
  val m = Modifier.clip(RadiusCard).background(theme.surface)
  Column((if (theme.dark) m else m.border(1.dp, theme.line, RadiusCard)).fillMaxWidth().padding(vertical = 4.dp), content = content)
  if (note != null) Text(note, Modifier.padding(horizontal = 4.dp), Variant.Caption)
}

/** The shell of a row: its name on the left, a bar that lights up while you're in it, whatever sits on the right. */
@Composable
private fun RowShell(label: String, focused: Boolean, modifier: Modifier, hint: String?, content: @Composable () -> Unit) {
  val bar by animateColorAsState(if (focused) theme.primary else theme.surface.copy(alpha = 0f), label = "bar")
  Row(modifier.fillMaxWidth().heightIn(min = 54.dp).padding(end = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Box(Modifier.size(4.dp, 26.dp).background(bar, CircleShape))
    Column(Modifier.widthIn(max = 190.dp).padding(vertical = 8.dp)) {
      Text(label, tone = if (focused) Tone.Primary else Tone.Muted, weight = if (focused) 500 else 400, maxLines = 2)
      if (hint != null) Text(hint, variant = Variant.Caption, tone = Tone.Subtle)
    }
    Box(Modifier.weight(1f), Alignment.CenterEnd) { content() }
  }
}

/** One thing to fill in: tap anywhere on the row and type; the value sits on the right. `money` shows it as ₹1,50,000. */
@Composable
fun FormRow(
  label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, placeholder: String = "Optional", hint: String? = null, money: Boolean = false,
  number: Boolean = false, suffix: String? = null, enabled: Boolean = true, last: Boolean = false,
) {
  val fr = remember { FocusRequester() }
  var focused by remember { mutableStateOf(false) }
  val figures = money || number
  // The field's own copy, for the cursor: arriving by the keyboard's Next puts it after what's there, not before.
  var text by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
  if (text.text != value) text = TextFieldValue(value, TextRange(value.length))
  val style = textStyle(Variant.Body, weight = 600, size = Size.Xl2, align = TextAlign.End, family = if (figures) FontFigures else null, color = if (enabled) null else theme.fgMuted)
  RowShell(label, focused, modifier.keepInView().tap(enabled = enabled) { runCatching { fr.requestFocus() } }, hint) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      BasicTextField(
        text,
        { new ->
          val clean = if (figures) amountText(new.text) else new.text
          text = if (clean == new.text) new else TextFieldValue(clean, TextRange((new.selection.end - (new.text.length - clean.length)).coerceIn(0, clean.length)))
          if (clean != value) onChange(clean)
        },
        Modifier.weight(1f).focusRequester(fr).onFocusChanged {
          if (it.isFocused && !focused) text = text.copy(selection = TextRange(text.text.length))
          focused = it.isFocused
        }.semantics { contentDescription = label }, enabled = enabled, textStyle = style, singleLine = true,
        keyboardOptions = KeyboardOptions(if (figures) KeyboardCapitalization.None else KeyboardCapitalization.Words, keyboardType = if (figures) KeyboardType.Decimal else KeyboardType.Text, imeAction = if (last) ImeAction.Done else ImeAction.Next),
        visualTransformation = if (money) RupeeVisual else VisualTransformation.None, cursorBrush = SolidColor(theme.primary),
        decorationBox = { inner ->
          Box(contentAlignment = Alignment.CenterEnd) {
            if (value.isEmpty()) Text(if (money && placeholder.firstOrNull()?.isDigit() == true) "₹$placeholder" else placeholder, tone = Tone.Subtle, align = TextAlign.End, maxLines = 1)
            inner()
          }
        },
      )
      if (suffix != null) Text(suffix, tone = Tone.Muted)
    }
  }
}

/** A date on a row; the value is the "DD/MM/YYYY" text the forms keep. */
@Composable
fun DateRow(label: String, value: String, onChange: (String) -> Unit, hint: String? = null) {
  val ctx = LocalContext.current
  val ms = parseDate(value)
  RowShell(label, false, Modifier.pressable(0.99f, label = "$label: ${if (ms != null) dateLabel(ms) else "not set"}") { pickDate(ctx, ms) { onChange(toInputDate(it)) } }, hint) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(if (ms != null) dateLabel(ms) else "Pick a date", weight = if (ms != null) 600 else 400, size = if (ms != null) Size.Xl2 else null, tone = if (ms != null) Tone.Default else Tone.Subtle, maxLines = 1)
      Icon("calendar", 16, theme.fgMuted)
    }
  }
}

/** A choice on a row (a bank, say): tap for its sheet; `leading` (a logo) and the value sit on the right. */
@Composable
fun PickRow(label: String, value: String?, onPress: () -> Unit, placeholder: String = "Choose", leading: (@Composable () -> Unit)? = null) {
  RowShell(label, false, Modifier.pressable(0.99f, label = "$label: ${value ?: "not set"}", onPress = onPress), null) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      if (value != null) leading?.invoke()
      Text(value ?: placeholder, weight = if (value != null) 600 else 400, size = if (value != null) Size.Xl2 else null, tone = if (value != null) Tone.Default else Tone.Subtle, maxLines = 1)
      Icon("chevronDown", 16, theme.fgMuted)
    }
  }
}

/** Between rows, starting under their names. */
@Composable
fun RowDivider() = Divider(Modifier.padding(start = 16.dp))

/** The one big amount of a form, typed straight into the headline. */
@Composable
fun BigAmount(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, enabled: Boolean = true, signed: Boolean = false) {
  val fr = remember { FocusRequester() }
  val style = textStyle(weight = 600, px = 46, line = 54, letterSpacing = -1.6, family = FontFigures)
  Box(modifier.fillMaxWidth().keepInView().tap(enabled = enabled) { runCatching { fr.requestFocus() } }) {
    BasicTextField(
      value, { onChange((if (signed && it.trimStart().startsWith("-")) "-" else "") + amountText(it).take(13)) }, Modifier.fillMaxWidth().focusRequester(fr).semantics { contentDescription = label }, enabled = enabled, textStyle = style, singleLine = true,
      // signed: the number pad has no minus, so a balance that can go below zero gets the full keyboard.
      keyboardOptions = KeyboardOptions(keyboardType = if (signed) KeyboardType.Text else KeyboardType.Decimal, imeAction = ImeAction.Next), visualTransformation = RupeeVisual, cursorBrush = SolidColor(theme.primary),
      decorationBox = { inner ->
        if (value.isEmpty()) Text("₹0", weight = 600, px = 46, line = 54, letterSpacing = -1.6, family = FontFigures, color = theme.lineStrong)
        inner()
      },
    )
  }
}
