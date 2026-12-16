package com.pettagam.app.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.pettagam.app.App
import com.pettagam.app.R
import com.pettagam.app.lib.Kv

data class FontChoice(val id: String, val name: String, val description: String, val family: FontFamily)
data class TextScale(val id: String, val label: String, val scale: Float)

private fun family(r: Int, m: Int, s: Int, b: Int, x: Int = b) = FontFamily(
  Font(r, FontWeight.W400), Font(m, FontWeight.W500), Font(s, FontWeight.W600), Font(b, FontWeight.W700), Font(x, FontWeight.W800),
)

val FONTS = listOf(
  FontChoice("golos", "Golos", "Warm and clear (default)", family(R.font.golos_regular, R.font.golos_medium, R.font.golos_semibold, R.font.golos_bold, R.font.golos_extrabold)),
  FontChoice("system", "System", "Your phone’s own font", FontFamily.Default),
  FontChoice("manrope", "Manrope", "Modern and geometric", family(R.font.manrope_regular, R.font.manrope_medium, R.font.manrope_semibold, R.font.manrope_bold, R.font.manrope_extrabold)),
  FontChoice("nunito", "Nunito", "Rounded and friendly", family(R.font.nunito_regular, R.font.nunito_medium, R.font.nunito_semibold, R.font.nunito_bold, R.font.nunito_extrabold)),
  FontChoice("sora", "Sora", "Wide and futuristic", family(R.font.sora_regular, R.font.sora_medium, R.font.sora_semibold, R.font.sora_bold, R.font.sora_extrabold)),
  FontChoice("lexend", "Lexend", "Made for easy reading", family(R.font.lexend_regular, R.font.lexend_medium, R.font.lexend_semibold, R.font.lexend_bold, R.font.lexend_extrabold)),
  FontChoice("space", "Space Grotesk", "Quirky and techy", family(R.font.space_grotesk_regular, R.font.space_grotesk_medium, R.font.space_grotesk_semibold, R.font.space_grotesk_bold)),
)

val TEXT_SCALES = listOf(
  TextScale("small", "Small", 0.92f), TextScale("default", "Default", 1f), TextScale("large", "Large", 1.12f), TextScale("xlarge", "Extra large", 1.25f),
)

val FontDisplay = FontFamily(Font(R.font.fraunces_semibold, FontWeight.W600))
val FontTamil = FontFamily(Font(R.font.noto_tamil_bold, FontWeight.W700))
val FontSymbols = FontFamily(Font(R.font.material_symbols))

/** Home's big figures: squarer, instrument-like numerals, whatever the interface font is. */
val FontFigures = FONTS.first { it.id == "space" }.family

fun fontById(id: String) = FONTS.find { it.id == id } ?: FONTS[0]
fun scaleById(id: String) = TEXT_SCALES.find { it.id == id } ?: TEXT_SCALES[1]

/** Colours for chart series. Distinct mid-tones that read on light and dark. */
val SERIES_COLORS = listOf("#1D6FE0", "#E4572E", "#29BF12", "#F3A712", "#A846A0", "#00A6A6", "#8D0801", "#5E6472")

/** Settings → Appearance, saved on the device. preference: "system" | "light" | "dark". */
object ThemePreference {
  var preference by mutableStateOf("system"); private set
  var palette by mutableStateOf("vault"); private set
  var font by mutableStateOf("golos"); private set
  var textScale by mutableStateOf("default"); private set

  fun choosePreference(v: String) { preference = v; Kv.setItem("appearance.theme", v) }
  fun choosePalette(v: String) { palette = v; Kv.setItem("appearance.palette", v); AppIcon.apply(App.ctx, v) }
  fun chooseFont(v: String) { font = v; Kv.setItem("appearance.font", v) }
  fun chooseTextScale(v: String) { textScale = v; Kv.setItem("appearance.textScale", v) }

  fun restore() {
    preference = Kv.getItem("appearance.theme")?.takeIf { it in listOf("system", "light", "dark") } ?: "system"
    palette = paletteById(Kv.getItem("appearance.palette") ?: "vault").id
    AppIcon.apply(App.ctx, palette) // a restored backup can bring a palette the icon has not caught up with
    font = fontById(Kv.getItem("appearance.font") ?: "golos").id
    textScale = scaleById(Kv.getItem("appearance.textScale") ?: "default").id
  }
}

fun colorsFor(paletteId: String, dark: Boolean): AppColors {
  val p = paletteById(paletteId)
  return AppColors(((if (dark) BASE_DARK else BASE_LIGHT) + (if (dark) p.dark else p.light)).mapValues { hex(it.value) }, dark)
}

private val LocalColors = staticCompositionLocalOf { colorsFor("vault", false) }

/** The current design tokens: `theme.primary`, `theme.fgMuted`, `theme.dark`. */
val theme: AppColors
  @Composable get() = LocalColors.current

@Composable
fun PettagamTheme(content: @Composable () -> Unit) {
  val dark = when (ThemePreference.preference) { "light" -> false; "dark" -> true; else -> isSystemInDarkTheme() }
  val c = remember(ThemePreference.palette, dark) { colorsFor(ThemePreference.palette, dark) }
  // Material parts we use (sheets, spinners) take the same colours.
  val scheme = if (dark) darkColorScheme(primary = c.primary, surface = c.surface, background = c.canvas, onSurface = c.fg)
  else lightColorScheme(primary = c.primary, surface = c.surface, background = c.canvas, onSurface = c.fg)
  CompositionLocalProvider(LocalColors provides c) { MaterialTheme(colorScheme = scheme, content = content) }
}
