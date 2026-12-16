package com.pettagam.app.ui

import com.pettagam.app.theme.FontFigures
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.pettagam.app.theme.FontDisplay
import com.pettagam.app.theme.ThemePreference
import com.pettagam.app.theme.fontById
import com.pettagam.app.theme.scaleById
import com.pettagam.app.theme.theme
import kotlin.math.roundToInt

/** Type scale: Tailwind's names → size / line height, before the user's text size. */
enum class Size(val px: Int, val line: Int) {
  Xs(11, 15), Sm(12, 16), Base(13, 18), Lg(14, 19), Xl(15, 20), Xl2(16, 22), Xl3(18, 24), Xl4(20, 26), Xl5(24, 30), Xl6(32, 38)
}

enum class Variant { Display, Title, Heading, Body, Muted, Label, Small, Caption, Eyebrow }

enum class Tone { Default, Muted, Subtle, Primary, Success, Danger, Warning, Brass, OnPrimary, OnHero }

@Composable
fun toneColor(t: Tone): Color = when (t) {
  Tone.Default -> theme.fg
  Tone.Muted -> theme.fgMuted
  Tone.Subtle -> theme.fgSubtle
  Tone.Primary -> theme.primary
  Tone.Success -> theme.success
  Tone.Danger -> theme.danger
  Tone.Warning -> theme.warning
  Tone.Brass -> theme.brassFg
  Tone.OnPrimary -> theme.onPrimary
  Tone.OnHero -> theme.onHero
}

/**
 * The style for a variant, with overrides. `size` is a step of the scale (follows the user's text size);
 * `px` is a fixed size (the `text-[28px]` classes). weight: 400 | 500 | 600 | 700 | 800.
 */
@Composable
fun textStyle(
  variant: Variant = Variant.Body, weight: Int? = null, tone: Tone? = null, color: Color? = null, size: Size? = null,
  px: Number? = null, line: Number? = null, align: TextAlign? = null, tabular: Boolean = false, letterSpacing: Number? = null, family: FontFamily? = null,
): TextStyle {
  val (s, w, t) = when (variant) {
    Variant.Display -> Triple(Size.Xl6, 600, Tone.Default)
    Variant.Title -> Triple(Size.Xl5, 600, Tone.Default)
    Variant.Heading -> Triple(Size.Xl, 500, Tone.Default)
    Variant.Body -> Triple(Size.Lg, 400, Tone.Default)
    Variant.Muted -> Triple(Size.Base, 400, Tone.Muted)
    Variant.Label -> Triple(Size.Base, 500, Tone.Muted)
    Variant.Small -> Triple(Size.Sm, 400, Tone.Muted)
    Variant.Caption -> Triple(Size.Xs, 400, Tone.Muted)
    Variant.Eyebrow -> Triple(Size.Xs, 500, Tone.Subtle)
  }
  val step = size ?: s
  val k = scaleById(ThemePreference.textScale).scale
  val fontPx = px?.toFloat() ?: (step.px * k).roundToInt().toFloat()
  val linePx = line?.toFloat() ?: if (px != null) px.toFloat() * 1.3f else if (variant == Variant.Display) 36f else (step.line * k).roundToInt().toFloat()
  val track = letterSpacing?.toFloat() ?: when (variant) { Variant.Display -> -0.6f; Variant.Eyebrow -> 0.9f; else -> 0f }
  return TextStyle(
    color = color ?: toneColor(tone ?: t),
    fontFamily = family ?: if (variant == Variant.Display) FontDisplay else fontById(ThemePreference.font).family,
    fontWeight = FontWeight(weight ?: w),
    fontSize = fontPx.sp,
    lineHeight = linePx.sp,
    letterSpacing = track.sp,
    textAlign = align ?: TextAlign.Unspecified,
    fontFeatureSettings = if (tabular) "tnum" else null,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
  )
}

/** Typography: pick a `variant` for size + weight and a `tone` for colour. Eyebrow text is uppercased. */
@Composable
fun Text(
  text: String, modifier: Modifier = Modifier, variant: Variant = Variant.Body, weight: Int? = null, tone: Tone? = null, color: Color? = null,
  size: Size? = null, px: Number? = null, line: Number? = null, align: TextAlign? = null, maxLines: Int = Int.MAX_VALUE, tabular: Boolean = false,
  letterSpacing: Number? = null, family: FontFamily? = null, underline: Boolean = false,
  /** Shrink to fit one line (RN's adjustsFontSizeToFit), down to half size. */
  fit: Boolean = false,
) {
  val style = textStyle(variant, weight, tone, color, size, px, line, align, tabular, letterSpacing, family)
  BasicText(
    if (variant == Variant.Eyebrow) text.uppercase() else text, modifier,
    if (underline) style.copy(textDecoration = TextDecoration.Underline) else style,
    maxLines = if (fit) 1 else maxLines, overflow = TextOverflow.Ellipsis,
    autoSize = if (fit) TextAutoSize.StepBased(style.fontSize * 0.5f, style.fontSize, 0.5.sp) else null,
  )
}

@Composable
fun Text(
  text: AnnotatedString, modifier: Modifier = Modifier, variant: Variant = Variant.Body, weight: Int? = null, tone: Tone? = null, color: Color? = null,
  size: Size? = null, px: Number? = null, line: Number? = null, align: TextAlign? = null, maxLines: Int = Int.MAX_VALUE, tabular: Boolean = false,
) = BasicText(text, modifier, textStyle(variant, weight, tone, color, size, px, line, align, tabular), maxLines = maxLines, overflow = TextOverflow.Ellipsis)

/** Money: one line, tabular figures, signed by the caller (+ / −). */
@Composable
fun Amount(text: String, modifier: Modifier = Modifier, size: Number = 15, weight: Int = 500, color: Color? = null, tone: Tone? = null, align: TextAlign? = null, letterSpacing: Number? = null) =
  Text(text, modifier, weight = weight, color = color, tone = tone, px = size, line = (size.toFloat() * 1.3f).roundToInt(), align = align, maxLines = 1, letterSpacing = letterSpacing,
    // Headline figures take the instrument numerals; smaller ones line up in columns.
    tabular = size.toFloat() < 20, family = if (size.toFloat() >= 20) FontFigures else null)
