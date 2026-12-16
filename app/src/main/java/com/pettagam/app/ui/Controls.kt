package com.pettagam.app.ui

import android.app.DatePickerDialog
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pettagam.app.components.Icon
import com.pettagam.app.lib.dateLabel
import com.pettagam.app.lib.haptic
import com.pettagam.app.lib.parseDate
import com.pettagam.app.lib.toInputDate
import com.pettagam.app.theme.springSnappy
import com.pettagam.app.theme.theme
import java.util.Calendar
import kotlin.math.hypot

enum class ButtonVariant { Primary, Brass, Secondary, Tinted, Danger, Link }
enum class ButtonSize { Sm, Md, Lg }

/** primary: one per screen · secondary: the rest · tinted: soft inline · brass: add · link: text · danger: destructive. */
@Composable
fun Button(
  title: String, onPress: () -> Unit, modifier: Modifier = Modifier, variant: ButtonVariant = ButtonVariant.Primary, size: ButtonSize = ButtonSize.Md,
  fullWidth: Boolean = false, enabled: Boolean = true, loading: Boolean = false, icon: String? = null, trailingIcon: String? = null, label: String? = null,
) {
  val c = theme
  val shape = when (size) { ButtonSize.Sm -> RadiusChip; ButtonSize.Md -> RadiusButton; ButtonSize.Lg -> CircleShape }
  val (bg, ink) = when (variant) {
    ButtonVariant.Primary -> c.primary to c.onPrimary
    ButtonVariant.Brass -> c.brass to c.onBrass
    ButtonVariant.Secondary -> c.surface to c.fg
    ButtonVariant.Tinted -> c.primarySoft to c.primary
    ButtonVariant.Danger -> c.surface to c.danger
    ButtonVariant.Link -> Color.Transparent to c.primary
  }
  val h = when (size) { ButtonSize.Sm -> 36.dp; ButtonSize.Md -> if (variant == ButtonVariant.Link) 40.dp else 44.dp; ButtonSize.Lg -> 54.dp }
  val px = when (size) { ButtonSize.Sm -> 12.dp; ButtonSize.Md -> 16.dp; ButtonSize.Lg -> 20.dp }
  val off = !enabled || loading
  val tapHaptic = if (variant == ButtonVariant.Primary || variant == ButtonVariant.Brass) "light" else null
  var m = modifier.let { if (fullWidth) it.fillMaxWidth() else it }.pressable(hapticKind = tapHaptic, enabled = !off, label = label, onPress = onPress).dim(off)
  if (variant == ButtonVariant.Primary && size == ButtonSize.Md && !off) m = m.shadowPrimary(shape)
  m = m.clip(shape).background(bg)
  if (variant == ButtonVariant.Secondary) m = m.border(1.5.dp, c.borderStrong, shape)
  if (variant == ButtonVariant.Danger) m = m.border(1.5.dp, c.danger, shape)
  Row(m.height(h).padding(horizontal = px), Arrangement.spacedBy(if (size == ButtonSize.Sm) 6.dp else 8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
    if (loading) CircularProgressIndicator(Modifier.size(20.dp), color = ink, strokeWidth = 2.dp)
    else {
      val i = if (size == ButtonSize.Sm) 16 else 18
      if (icon != null) Icon(icon, i, ink)
      Text(title, weight = 500, size = if (size == ButtonSize.Sm) Size.Base else Size.Xl, color = ink, align = TextAlign.Center, maxLines = 1)
      if (trailingIcon != null) Icon(trailingIcon, i, ink, 2f)
    }
  }
}

/** Square 40dp icon-only control (header actions). */
@Composable
fun IconButton(icon: String, label: String, onPress: () -> Unit, modifier: Modifier = Modifier) = Box(
  modifier.pressable(0.94f, label = label, onPress = onPress).clip(RadiusInput).background(theme.surface).border(1.dp, theme.line, RadiusInput).size(40.dp),
  Alignment.Center,
) { Icon(icon, 18, theme.fg) }

/** The app's one back button. tone: "surface" on the canvas, "hero" frosted on hero headers. */
@Composable
fun BackButton(tone: String = "surface", onPress: () -> Unit = { com.pettagam.app.nav.router.back() }) = Box(
  Modifier.pressable(0.92f, "selection", label = "Back", onPress = onPress).clip(CircleShape)
    .background(if (tone == "hero") Color.White.copy(alpha = 0.15f) else theme.fill).size(40.dp),
  Alignment.Center,
) { Icon("chevronLeft", 20, if (tone == "hero") theme.onHero else theme.fg, 2.2f) }

/** Input-like box look (fields, date, pickers, search): white with a hairline and soft shadow; dark: flat fill. Set the height after it. */
fun Modifier.fieldSurface(radius: Int = 12, focused: Boolean = false, error: Boolean = false): Modifier = composed {
  val c = theme
  val shape = RoundedCornerShape(radius.dp)
  val edge = when { error -> c.danger; focused -> c.primary; c.dark -> Color.Transparent; else -> c.line }
  (if (focused && !error) Modifier.border(3.dp, c.focus.copy(alpha = 0.2f), RoundedCornerShape((radius + 3).dp)) else Modifier)
    .shadowCard(shape).clip(shape).background(if (c.dark && !focused) c.fill else c.surface).border(1.dp, edge, shape)
}

/** Bare input: theme font, colour and placeholder. Wrap it in [Field] when it needs a label, border and error line. */
@Composable
fun TextInput(
  value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, placeholder: String? = null, keyboard: KeyboardType = KeyboardType.Text,
  capitalization: KeyboardCapitalization = KeyboardCapitalization.Sentences, imeAction: ImeAction = ImeAction.Default, onSubmit: (() -> Unit)? = null,
  multiline: Boolean = false, enabled: Boolean = true, autoFocus: Boolean = false, focusRequester: FocusRequester? = null, autoCorrect: Boolean = true,
  visual: VisualTransformation = VisualTransformation.None, align: TextAlign? = null, maxLength: Int? = null, onFocus: (Boolean) -> Unit = {},
) {
  val fr = focusRequester ?: remember { FocusRequester() }
  if (autoFocus) LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
  val style = textStyle(Variant.Body, align = align)
  BasicTextField(
    value, { if (maxLength == null || it.length <= maxLength) onChange(it) },
    modifier.focusRequester(fr).onFocusChanged { onFocus(it.isFocused) }, enabled = enabled, textStyle = style, singleLine = !multiline,
    keyboardOptions = KeyboardOptions(capitalization, autoCorrect, keyboard, imeAction), keyboardActions = KeyboardActions { if (onSubmit != null) onSubmit() else defaultKeyboardAction(imeAction) },
    visualTransformation = visual, cursorBrush = SolidColor(theme.primary),
    decorationBox = { inner ->
      Box(contentAlignment = if (multiline) Alignment.TopStart else Alignment.CenterStart) {
        if (value.isEmpty() && placeholder != null) Text(placeholder, Modifier.fillMaxWidth(), tone = Tone.Subtle, align = align, maxLines = if (multiline) 4 else 1)
        inner()
      }
    },
  )
}

/** Labelled input, 40dp. Focused = primary border + soft ring. `error` replaces `hint`. `prefix` e.g. "₹"; `accessory` sits inside on the right. */
@Composable
fun Field(
  label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, placeholder: String? = null, prefix: String? = null, error: String? = null, hint: String? = null,
  keyboard: KeyboardType = KeyboardType.Text, capitalization: KeyboardCapitalization = KeyboardCapitalization.Sentences, imeAction: ImeAction = ImeAction.Default,
  onSubmit: (() -> Unit)? = null, multiline: Boolean = false, enabled: Boolean = true, autoFocus: Boolean = false, focusRequester: FocusRequester? = null, autoCorrect: Boolean = true,
  visual: VisualTransformation = VisualTransformation.None, maxLength: Int? = null, compact: Boolean = false, onFocus: (Boolean) -> Unit = {}, accessory: (@Composable () -> Unit)? = null,
) {
  var focused by remember { mutableStateOf(false) }
  val fr = focusRequester ?: remember { FocusRequester() }
  Column(modifier.fillMaxWidth().keepInView(), Arrangement.spacedBy(6.dp)) {
    Text(label, variant = Variant.Small)
    Row(
      Modifier.tap(enabled = enabled) { runCatching { fr.requestFocus() } }.fieldSurface(if (compact) 10 else 12, focused, error != null).fillMaxWidth()
        .let { if (multiline) it.heightIn(min = 104.dp, max = 240.dp).padding(horizontal = 12.dp, vertical = 10.dp) else it.height(if (compact) 36.dp else 40.dp).padding(horizontal = 12.dp) },
      Arrangement.spacedBy(10.dp), if (multiline) Alignment.Top else Alignment.CenterVertically,
    ) {
      if (prefix != null) {
        Text(prefix, weight = 500, tone = Tone.Muted)
        Box(Modifier.width(1.dp).height(24.dp).background(theme.line))
      }
      TextInput(
        value, onChange, Modifier.weight(1f).semantics { contentDescription = label }, placeholder, keyboard, capitalization, imeAction, onSubmit, multiline, enabled, autoFocus, fr, autoCorrect, visual,
        maxLength = maxLength, onFocus = { focused = it; onFocus(it) },
      )
      accessory?.invoke()
    }
    if (error != null) Text(error, variant = Variant.Small, weight = 500, tone = Tone.Danger)
    else if (hint != null) Text(hint, variant = Variant.Caption, tone = Tone.Subtle)
  }
}

/** Date picker that looks like a Field. Value is the "DD/MM/YYYY" string the forms keep (empty = not set). */
@Composable
fun DateField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, hint: String? = null) {
  val ctx = LocalContext.current
  val ms = parseDate(value)
  Column(modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
    Text(label, variant = Variant.Small)
    Row(
      Modifier.pressable(0.99f, label = "$label: ${if (ms != null) dateLabel(ms) else "not set"}") { pickDate(ctx, ms) { onChange(toInputDate(it)) } }
        .fieldSurface().fillMaxWidth().height(40.dp).padding(horizontal = 12.dp),
      Arrangement.SpaceBetween, Alignment.CenterVertically,
    ) {
      Text(if (ms != null) dateLabel(ms) else "Pick a date", tone = if (ms != null) Tone.Default else Tone.Subtle)
      Icon("calendar", 18, theme.fgMuted)
    }
    if (hint != null) Text(hint, variant = Variant.Caption, tone = Tone.Subtle)
  }
}

/** The system date dialog; `onPick` gets local midnight. */
fun pickDate(ctx: android.content.Context, ms: Long?, onPick: (Long) -> Unit) {
  val c = Calendar.getInstance().apply { if (ms != null) timeInMillis = ms }
  val style = if (ctx.resources.configuration.uiMode and 0x30 == 0x20) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
  DatePickerDialog(ctx, style, { _, y, m, d -> onPick(Calendar.getInstance().apply { clear(); set(y, m, d) }.timeInMillis) }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
}

data class Choice(val value: String, val label: String, val color: Color? = null)

/** Single-choice chips that wrap. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Chips(options: List<Choice>, value: String?, onChange: (String) -> Unit, modifier: Modifier = Modifier, label: String? = null) {
  Column(modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
    if (label != null) Text(label, variant = Variant.Label)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      for (o in options) {
        val active = o.value == value
        Row(
          Modifier.pressable(0.96f, selected = active) { if (!active) haptic.selection(); onChange(o.value) }
            .clip(RadiusChip).background(if (active) theme.primary else theme.primarySoft).height(28.dp).padding(horizontal = 12.dp),
          Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
        ) {
          if (o.color != null && !active) Box(Modifier.size(8.dp).background(o.color, CircleShape))
          Text(o.label, variant = Variant.Small, weight = 500, color = if (active) theme.onPrimary else theme.primaryFg, maxLines = 1)
        }
      }
    }
  }
}

/** Two or three exclusive views: a sunken track with a raised active segment. */
@Composable
fun SegmentedControl(options: List<Choice>, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
  val c = theme
  Row(modifier.fillMaxWidth().height(40.dp).background(c.fill, RadiusInput).padding(4.dp)) {
    for (o in options) {
      val active = o.value == value
      var m = Modifier.weight(1f).pressable(0.98f, role = Role.Tab, selected = active) { if (!active) haptic.selection(); onChange(o.value) }
      if (active) m = m.shadowCard(RadiusChip).clip(RadiusChip).background(if (c.dark) c.raised else c.surface)
      Box(m.fillMaxHeight().fillMaxWidth(), Alignment.Center) { Text(o.label, variant = Variant.Label, tone = if (active) Tone.Default else Tone.Muted, maxLines = 1) }
    }
  }
}

@Composable
private fun Track(value: Boolean, disabled: Boolean) {
  val p by animateFloatAsState(if (value) 1f else 0f, springSnappy(), label = "switch")
  val bg by animateColorAsState(if (value) theme.primary else theme.lineStrong, label = "track")
  Box(Modifier.dim(disabled).size(48.dp, 28.dp).background(bg, CircleShape).padding(3.dp), Alignment.CenterStart) {
    Box(Modifier.offset(x = (20 * p).dp).size(22.dp).background(Color.White, CircleShape))
  }
}

/** On/off control. Prefer [SwitchRow] in settings so the label is part of the tap target. */
@Composable
fun Switch(value: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true, label: String? = null) =
  Box(Modifier.pressable(1f, "selection", enabled, label, Role.Switch) { onChange(!value) }.semantics { stateDescription = if (value) "On" else "Off" }) { Track(value, !enabled) }

/** A setting: title and optional description on the left, the switch on the right; the whole row toggles. */
@Composable
fun SwitchRow(title: String, value: Boolean, onChange: (Boolean) -> Unit, description: String? = null, enabled: Boolean = true) = Row(
  Modifier.fillMaxWidth().pressable(1f, "selection", enabled, role = Role.Switch) { onChange(!value) }.semantics { stateDescription = if (value) "On" else "Off" },
  Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
  Column(Modifier.weight(1f)) {
    Text(title, weight = 500)
    if (description != null) Text(description, variant = Variant.Small)
  }
  Track(value, !enabled)
}

/** Rounded square that fills and pops a check in. Omit onChange when a parent row handles the press. */
@Composable
fun Checkbox(checked: Boolean, onChange: ((Boolean) -> Unit)? = null, enabled: Boolean = true, label: String? = null, size: Int = 22) {
  val c = theme
  val p by animateFloatAsState(if (checked) 1f else 0f, springSnappy(), label = "check")
  val shape = RoundedCornerShape((size * 0.3f).dp)
  val q = p.coerceIn(0f, 1f)
  Box(
    (if (onChange != null) Modifier.pressable(0.92f, "selection", enabled, label, Role.Checkbox) { onChange(!checked) }.semantics { stateDescription = if (checked) "Checked" else "Not checked" } else Modifier)
      .alpha(if (enabled) 1f else 0.45f).clip(shape).background(androidx.compose.ui.graphics.lerp(c.surface, c.primary, q))
      .border(1.5.dp, androidx.compose.ui.graphics.lerp(c.borderStrong, c.primary, q), shape).size(size.dp),
    Alignment.Center,
  ) { Box(Modifier.alpha(q).scale(0.5f + p * 0.5f)) { Icon("check", (size * 0.68f).toInt(), c.onPrimary, 2.8f) } }
}

/** The app's search field (magnifier, text, clear ×). */
@Composable
fun SearchBox(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) = Row(
  modifier.fieldSurface().fillMaxWidth().height(40.dp).padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
) {
  Icon("search", 16, theme.fgSubtle)
  TextInput(value, onChange, Modifier.weight(1f).semantics { contentDescription = placeholder }, placeholder, imeAction = ImeAction.Search, autoCorrect = false)
  if (value.isNotEmpty()) Box(Modifier.tap("Clear search") { onChange("") }.padding(4.dp)) { Icon("close", 16, theme.fgSubtle) }
}

/** The big ₹ amount entry. `hero` = white on the dark hero header. A ghost 0 shows until the first digit. */
@Composable
fun AmountInput(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, hero: Boolean = false, autoFocus: Boolean = false, enabled: Boolean = true, label: String = "Amount in rupees") {
  val c = theme
  val fr = remember { FocusRequester() }
  if (autoFocus) LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
  val ink = if (hero) c.onHero else c.fg
  val ghost = if (hero) c.onHeroSoft else c.fgSubtle
  val px = if (hero) 44 else 34
  val line = if (hero) 54 else 42
  Row(modifier.keepInView().tap(enabled = enabled) { runCatching { fr.requestFocus() } }, Arrangement.Center, Alignment.CenterVertically) {
    Text("₹", Modifier.padding(end = 4.dp), weight = 500, px = if (hero) 30 else 24, color = if (value.isEmpty()) ghost else ink)
    BasicTextField(
      value, onChange, Modifier.width(IntrinsicSize.Min).widthIn(min = 8.dp).focusRequester(fr).semantics { contentDescription = label }, enabled = enabled, singleLine = true,
      textStyle = textStyle(weight = 600, px = px, line = line, color = ink, tabular = true), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), cursorBrush = SolidColor(ink),
    )
    if (value.isEmpty()) Text("0", weight = 600, px = px, line = line, color = if (hero) ghost.copy(alpha = 0.5f) else ghost)
  }
}

/** The hero surface: a quiet gradient, a kolam-style dot grid fading from the top-right corner, three accent rings. Parent must clip. `colors` = light, mid, deep. */
@Composable
fun HeroBackdrop(modifier: Modifier = Modifier, colors: List<Color>? = null) {
  val c = theme
  val (light, mid, deep) = colors ?: listOf(c.heroTile, c.heroTop, c.hero)
  androidx.compose.foundation.Canvas(modifier) {
    val w = size.width
    val h = size.height
    drawRect(androidx.compose.ui.graphics.Brush.linearGradient(0f to light, 0.55f to mid, 1f to deep, start = Offset.Zero, end = Offset(w * 0.35f, h)))
    val step = 16.dp.toPx()
    var y = step / 2
    while (y < h) {
      var x = step / 2
      while (x < w) {
        // Radial fade from the top-right corner, in the box's own proportions (objectBoundingBox).
        val a = 1f - hypot((w - x) / w, y / h) / 0.96f
        if (a > 0.02f) drawCircle(Color.White.copy(alpha = 0.22f * a.coerceAtMost(1f)), 1.4.dp.toPx(), Offset(x, y))
        x += step
      }
      y += step
    }
    for ((r, a) in listOf(190 to 0.16f, 135 to 0.26f, 80 to 0.38f)) drawCircle(c.brass.copy(alpha = a), r.dp.toPx(), Offset(w, 0f), style = Stroke(1.5.dp.toPx()))
  }
}
