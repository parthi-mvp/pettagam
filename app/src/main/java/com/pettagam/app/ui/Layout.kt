package com.pettagam.app.ui

import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import android.os.Build
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.isImeVisible
import com.pettagam.app.theme.FontFigures
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pettagam.app.components.EmptyArt
import com.pettagam.app.components.Icon
import com.pettagam.app.components.isExtraIcon
import com.pettagam.app.lib.haptic
import com.pettagam.app.lib.monthRange
import com.pettagam.app.theme.theme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val RadiusChip = RoundedCornerShape(10.dp)
val RadiusInput = RoundedCornerShape(14.dp)
val RadiusButton = RoundedCornerShape(14.dp)
val RadiusCard = RoundedCornerShape(16.dp)
val RadiusPanel = RoundedCornerShape(24.dp)
val RadiusHero = RoundedCornerShape(28.dp)

/**
 * Scrollable page on `canvas`: 16 gutter, 10 between children. `tab` screens have no header, so they pad for
 * the status bar; the page blurs away under the tab bar, and under the status bar once scrolled. `footer` = one primary
 * action floating over the bottom of the page, which blurs away behind it; it steps aside while the keyboard is open,
 * leaving the room to the form.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Screen(tab: Boolean = false, footer: (@Composable ColumnScope.() -> Unit)? = null, scroll: ScrollState = rememberScrollState(), content: @Composable ColumnScope.() -> Unit) {
  if (tab) TabPage({ scroll.value > 0 }) { Page(true, footer, scroll, content) } else Page(false, footer, scroll, content)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Page(tab: Boolean, footer: (@Composable ColumnScope.() -> Unit)?, scroll: ScrollState, content: @Composable ColumnScope.() -> Unit) {
  val page = if (footer != null) rememberGraphicsLayer() else null
  Box(Modifier.fillMaxSize()) {
    Box(Modifier.fillMaxSize().let { if (page != null) it.drawWithContent { page.record { this@drawWithContent.drawContent() }; drawLayer(page) } else it }.background(theme.canvas).let { if (tab) it.statusBarsPadding() else it }) {
      Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(scroll).let { if (footer != null) it.navigationBarsPadding() else it }
          .padding(start = 16.dp, end = 16.dp, top = if (tab) 12.dp else 16.dp, bottom = if (tab) 172.dp else if (footer != null) 128.dp else 110.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp), content = content,
      )
    }
    if (page != null && footer != null && !WindowInsets.isImeVisible) FloatingFooter(page, Modifier.align(Alignment.BottomCenter), footer)
  }
}

/** A tab page: it blurs away under the tab bar (whose glass shows it), and under the status bar once `scrolled`. */
@Composable
fun TabPage(scrolled: () -> Boolean, content: @Composable () -> Unit) {
  val page = rememberGraphicsLayer()
  Box(Modifier.fillMaxSize()) {
    Box(Modifier.fillMaxSize().drawWithContent { page.record { this@drawWithContent.drawContent() }; drawLayer(page) }) { content() }
    val up by remember { derivedStateOf(scrolled) }
    val shown by animateFloatAsState(if (up) 1f else 0f, label = "statusBlur")
    val status = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    EdgeBlur(page, top = true, Modifier.align(Alignment.TopCenter).height(status + 20.dp).graphicsLayer { alpha = shown })
    EdgeBlur(page, top = false, Modifier.align(Alignment.BottomCenter).height(nav + 90.dp))
  }
}

/** The page under the action melts into a blur that deepens towards the bottom edge. */
@Composable
internal fun FloatingFooter(page: GraphicsLayer, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
  Box(modifier.fillMaxWidth()) {
    EdgeBlur(page, top = false, Modifier.matchParentSize())
    Column(Modifier.navigationBarsPadding().padding(start = 52.dp, end = 52.dp, top = 32.dp, bottom = 4.dp), content = content)
  }
}

/** A band of the page, blurred and tinted, deepening towards the screen edge it sits on (a plain fade before Android 12, which can't blur). */
@Composable
internal fun EdgeBlur(page: GraphicsLayer, top: Boolean, modifier: Modifier) {
  val canvas = theme.canvas
  val blurs = Build.VERSION.SDK_INT >= 31
  val mask = if (top) Brush.verticalGradient(0.7f to Color.Black, 1f to Color.Transparent) else Brush.verticalGradient(0f to Color.Transparent, 0.55f to Color.Black)
  val edge = canvas.copy(alpha = if (blurs) 0.75f else 1f)
  val tint = if (top) Brush.verticalGradient(0f to edge, 0.65f to canvas.copy(alpha = 0.45f), 1f to canvas.copy(alpha = 0f))
    else Brush.verticalGradient(0f to canvas.copy(alpha = 0f), 0.55f to canvas.copy(alpha = 0.4f), 1f to edge)
  Box(modifier.fillMaxWidth()) {
    if (blurs) Box(
      Modifier.matchParentSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent { drawContent(); drawRect(mask, blendMode = BlendMode.DstIn) },
    ) {
      Box(
        Modifier.fillMaxSize().graphicsLayer { renderEffect = BlurEffect(18.dp.toPx(), 18.dp.toPx(), TileMode.Clamp); clip = true }
          .drawBehind { translate(top = if (top) 0f else size.height - page.size.height) { drawLayer(page) } },
      )
    }
    Box(Modifier.matchParentSize().background(tint))
  }
}

/** Solid action bar riding on the keyboard, for the transaction form: Save stays in reach while the amount is typed. */
@Composable
fun StickyFooter(content: @Composable ColumnScope.() -> Unit) {
  Column(Modifier.fillMaxWidth().background(theme.canvas)) {
    Divider()
    Column(Modifier.windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars)).padding(horizontal = 16.dp, vertical = 12.dp), content = content)
  }
}

/** Tab page title: a large title, an optional one-line subtitle, and actions aligned to the title. */
@Composable
fun Header(title: String, subtitle: String? = null, actions: (@Composable RowScope.() -> Unit)? = null) {
  Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
      Text(title, Modifier.semantics { heading() }, Variant.Title, px = 28, line = 34, letterSpacing = -0.6, maxLines = 1)
      if (!subtitle.isNullOrEmpty()) Text(subtitle, variant = Variant.Small, maxLines = 1)
    }
    if (actions != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = actions)
  }
}

/** Small uppercase label over a group of rows or fields. */
@Composable
fun GroupLabel(text: String, modifier: Modifier = Modifier) = Text(text, modifier.padding(horizontal = 4.dp).semantics { heading() }, Variant.Eyebrow)

/** Section title: optional colour `dot`, a right-aligned `detail` (a total), or a trailing link. */
@Composable
fun SectionTitle(title: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}, detail: String? = null, dot: Color? = null) {
  Row(modifier.fillMaxWidth().defaultMinSize(minHeight = 28.dp).padding(horizontal = 2.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Row(Modifier.weight(1f), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
      if (dot != null) Box(Modifier.size(10.dp).background(dot, CircleShape))
      Text(title, Modifier.semantics { heading() }, Variant.Heading, size = Size.Xl2, letterSpacing = -0.2, maxLines = 1)
    }
    if (detail != null) Text(detail, variant = Variant.Label, tone = Tone.Default, tabular = true)
    if (action != null) Row(Modifier.tap(onPress = onAction), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
      Text(action, variant = Variant.Small, weight = 500, tone = Tone.Primary)
      Icon("chevronRight", 14, theme.primary, 2.4f)
    }
  }
}

enum class CardVariant { Surface, Hero, Brass }

/** THE card: every block on the canvas is this one. Pass `onPress` for a tappable card; `padded = false` for full-bleed. */
@Composable
fun Card(
  modifier: Modifier = Modifier, variant: CardVariant = CardVariant.Surface, padded: Boolean = true, gap: Dp = 8.dp, onPress: (() -> Unit)? = null,
  content: @Composable ColumnScope.() -> Unit,
) {
  val c = theme
  var m = modifier.fillMaxWidth()
  if (onPress != null) m = m.pressable(0.98f, onPress = onPress)
  m = when (variant) {
    // Flat: a plain hairline in light mode, none in dark, where the tone alone separates it (same as Panel).
    CardVariant.Surface -> m.clip(RadiusPanel).background(c.surface).let { if (c.dark) it else it.border(1.dp, c.line, RadiusPanel) }
    CardVariant.Hero -> m.shadowRaised(RadiusCard).clip(RadiusCard).background(c.hero)
    CardVariant.Brass -> m.clip(RadiusPanel).background(c.brassSoft)
  }
  Box(m) {
    if (variant == CardVariant.Hero) HeroBackdrop(Modifier.matchParentSize())
    Column(Modifier.fillMaxWidth().let { if (padded) it.padding(16.dp) else it }, Arrangement.spacedBy(gap), content = content)
  }
}

/** A titled group of form fields, flat by default; `card` for settings rows with no surface of their own. */
@Composable
fun FormSection(title: String? = null, card: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
  if (!card) Column(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.spacedBy(12.dp)) {
    if (title != null) GroupLabel(title)
    content()
  } else FormPanel(title) { Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp), content = content) }
}

/** Month stepper on a soft pill; can't go past this month. */
@Composable
fun MonthSwitcher(offset: Int, onChange: (Int) -> Unit) {
  val c = theme
  val label = SimpleDateFormat("MMMM yyyy", Locale.ENGLISH).format(Date(monthRange(offset).start))
  val atNow = offset >= 0
  @Composable
  fun arrow(icon: String, text: String, enabled: Boolean, d: Int) = Box(
    Modifier.pressable(0.92f, enabled = enabled, label = text) { haptic.selection(); onChange(offset + d) }
      .let { if (enabled) it.shadowCard(RadiusChip).clip(RadiusChip).background(if (c.dark) c.raised else c.surface) else it }.size(36.dp),
    Alignment.Center,
  ) { Icon(icon, 18, if (enabled) c.fg else c.fgSubtle, 2.2f) }
  Row(Modifier.fillMaxWidth().height(44.dp).background(c.fill, RadiusInput).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
    arrow("chevronLeft", "Previous month", true, -1)
    Text(label, Modifier.weight(1f), Variant.Label, tone = Tone.Default, align = TextAlign.Center)
    arrow("chevronRight", "Next month", !atNow, 1)
  }
}

@Composable
fun Divider(modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(1.dp).background(theme.line))

/** An empty list: an illustration (components/EmptyArt.kt), a line, and the action that fills it. */
@Composable
fun Empty(text: String, art: String? = null, action: (@Composable () -> Unit)? = null) {
  val h = LocalConfiguration.current.screenHeightDp
  Column(
    Modifier.fillMaxWidth().let { if (art != null) it.heightIn(min = (h * 0.56f).dp) else it }.padding(horizontal = 16.dp, vertical = if (art != null) 24.dp else 32.dp),
    Arrangement.spacedBy(if (art != null) 20.dp else 16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
  ) {
    if (art != null) EmptyArt(art)
    Text(text, Modifier.widthIn(max = 320.dp), Variant.Muted, align = TextAlign.Center)
    action?.invoke()
  }
}

/** Icon on a soft square. `color` (a category's own) overrides the tone: icon in it, tile a 13% tint. tone: "vault" | "brass". */
@Composable
fun IconTile(icon: String, tone: String = "vault", color: Color? = null, size: Int = 36) {
  val brass = tone == "brass"
  val bg = color?.copy(alpha = 0.133f) ?: if (brass) theme.brassSoft else theme.primarySoft
  Box(Modifier.size(size.dp).background(bg, RoundedCornerShape((size * 0.28f).dp)), Alignment.Center) {
    Icon(icon, Math.round(size * if (isExtraIcon(icon)) 0.58f else 0.47f), color ?: if (brass) theme.brassFg else theme.primary)
  }
}

/** List row: `leading` (or icon tile, or colour dot), title + subtitle, amount on the right; a chevron when it only navigates. */
@Composable
fun ListRow(
  title: String, modifier: Modifier = Modifier, subtitle: String? = null, subtitleColor: Color? = null, right: String? = null, rightColor: Color? = null,
  rightSub: String? = null, rightSubColor: Color? = null, dot: Color? = null, icon: String? = null, iconTone: String = "vault", iconColor: Color? = null,
  leading: (@Composable () -> Unit)? = null, onPress: (() -> Unit)? = null,
) {
  Row(
    modifier.fillMaxWidth().let { if (onPress != null) it.pressable(0.985f, onPress = onPress) else it }.padding(vertical = 10.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
  ) {
    if (leading != null) leading()
    else if (icon != null) IconTile(icon, iconTone, iconColor)
    else if (dot != null) Box(Modifier.size(10.dp).background(dot, CircleShape))
    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
      Text(title, weight = 500, size = Size.Lg, maxLines = 1)
      if (!subtitle.isNullOrEmpty()) Text(subtitle, variant = Variant.Small, weight = if (subtitleColor != null) 500 else 400, color = subtitleColor, maxLines = 1)
    }
    if (right != null || rightSub != null) Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
      if (right != null) Amount(right, size = 14, color = rightColor)
      if (rightSub != null) Text(rightSub, variant = Variant.Small, tabular = true, color = rightSubColor)
    }
    if (onPress != null && right == null && rightSub == null) Icon("chevronRight", 18, theme.fgSubtle)
  }
}

/** Horizontal share bar (category breakdown, allocation). */
@Composable
fun ShareBar(label: String, value: Double, max: Double, color: Color, right: String) {
  val w = if (max > 0) maxOf(0.02, value / max).coerceAtMost(1.0).toFloat() else 0f
  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
      Text(label, Modifier.weight(1f), weight = 500, size = Size.Base, maxLines = 1)
      Amount(right, size = 14)
    }
    Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(theme.fill)) {
      Box(Modifier.fillMaxWidth(w).height(6.dp).background(color, CircleShape))
    }
  }
}

@Composable
fun Stat(label: String, value: String, modifier: Modifier = Modifier, color: Color? = null) = Column(modifier, Arrangement.spacedBy(2.dp)) {
  Text(label, variant = Variant.Small)
  Text(value, Modifier.fillMaxWidth(), Variant.Heading, weight = 600, size = Size.Xl2, color = color, family = FontFigures, fit = true)
}

/** A choice in a sheet: leading tile/logo, title, optional subtitle and trailing mark; active = tinted. */
@Composable
fun OptionRow(
  title: String, onPress: () -> Unit, modifier: Modifier = Modifier, subtitle: String? = null, active: Boolean = false,
  trailing: (@Composable () -> Unit)? = null, leading: @Composable () -> Unit,
) {
  val shape = RoundedCornerShape(12.dp)
  Row(
    modifier.fillMaxWidth().pressable(0.98f, selected = active, onPress = onPress).clip(shape).background(if (active) theme.primarySoft else theme.surface)
      .border(1.dp, if (active) theme.primary else theme.line, shape).padding(horizontal = 10.dp, vertical = 8.dp),
    Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
  ) {
    leading()
    Column(Modifier.weight(1f)) {
      Text(title, weight = 500, size = Size.Lg, maxLines = 1)
      if (!subtitle.isNullOrEmpty()) Text(subtitle, variant = Variant.Small, maxLines = 1)
    }
    trailing?.invoke()
  }
}

internal fun Modifier.dim(disabled: Boolean) = if (disabled) alpha(0.5f) else this
