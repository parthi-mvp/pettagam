package com.pettagam.app.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pettagam.app.catalog.CATEGORY_CATALOG
import com.pettagam.app.catalog.symbolCodepoint
import com.pettagam.app.theme.FontSymbols

/**
 * Line icons from the Pettagam design system: 24px grid, 1.8px stroke, round caps/joins.
 * 22px in lists inside 44px tinted tiles (see IconTile).
 *
 * A category icon beyond the drawn set: any Material Symbols glyph ("ms:restaurant", 4,000 of them) or an
 * emoji ("emoji:🐶"). Stored as is in categories.icon.
 */
fun isExtraIcon(name: String) = name.startsWith("ms:") || name.startsWith("emoji:")

// Path data per icon (rects and circles turned into paths), generated from icons.tsx.
private val GLYPHS: Map<String, String> = mapOf(
  "home" to "M3 10.5L12 3l9 7.5V20a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1Z",
  "card" to "M4 5h16a2 2 0 0 1 2 2v10a2 2 0 0 1 -2 2h-16a2 2 0 0 1 -2 -2v-10a2 2 0 0 1 2 -2ZM2 10h20",
  "trend" to "M3 17l6-6 4 4 8-8M15 7h6v6",
  "pie" to "M12 3v9h9M21 12A9 9 0 1 1 12 3",
  "more" to "M5.5 3.5h3a2 2 0 0 1 2 2v3a2 2 0 0 1 -2 2h-3a2 2 0 0 1 -2 -2v-3a2 2 0 0 1 2 -2ZM15.5 3.5h3a2 2 0 0 1 2 2v3a2 2 0 0 1 -2 2h-3a2 2 0 0 1 -2 -2v-3a2 2 0 0 1 2 -2ZM5.5 13.5h3a2 2 0 0 1 2 2v3a2 2 0 0 1 -2 2h-3a2 2 0 0 1 -2 -2v-3a2 2 0 0 1 2 -2ZM15.5 13.5h3a2 2 0 0 1 2 2v3a2 2 0 0 1 -2 2h-3a2 2 0 0 1 -2 -2v-3a2 2 0 0 1 2 -2Z",
  "chevronRight" to "M9 18l6-6-6-6",
  "check" to "M5 12.5l4.5 4.5L19 7.5",
  "list" to "M8 6h13M8 12h13M8 18h13M3.5 6h.01M3.5 12h.01M3.5 18h.01",
  "plus" to "M12 5v14M5 12h14",
  "eye" to "M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7S2 12 2 12ZM9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0Z",
  "eyeOff" to "M10.6 5.1A10.4 10.4 0 0 1 12 5c6.5 0 10 7 10 7a17 17 0 0 1-2.7 3.6M6.6 6.6A17 17 0 0 0 2 12s3.5 7 10 7a9.7 9.7 0 0 0 5.4-1.6M9.9 9.9a3 3 0 0 0 4.2 4.2M3 3l18 18",
  "settings" to "M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0ZM19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3 1.7 1.7 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.5 1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.8 1.7 1.7 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1 1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1Z",
  "sms" to "M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2ZM8 9h8M8 13h5",
  "bulb" to "M9 18h6M10 21h4M12 3a6 6 0 0 0-4 10.5c.8.8 1 1.5 1 2.5h6c0-1 .2-1.7 1-2.5A6 6 0 0 0 12 3Z",
  "chit" to "M6 8a3 3 0 1 0 6 0a3 3 0 1 0 -6 0ZM14.5 9a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0ZM3 20a6 6 0 0 1 12 0M15 15a4.5 4.5 0 0 1 6 4.2",
  "repeat" to "M21 12a9 9 0 1 1-3-6.7M21 4v5h-5",
  "bag" to "M3 11h18M5 11l1.5 8h11L19 11M8 11V7a4 4 0 0 1 8 0v4",
  "fuel" to "M3 22V5a2 2 0 0 1 2-2h7a2 2 0 0 1 2 2v17M2 22h13M14 9h2a2 2 0 0 1 2 2v6a1.5 1.5 0 0 0 3 0V8l-3-3M6 8h5",
  "bank" to "M3 10l9-6 9 6M5 10v8M9 10v8M15 10v8M19 10v8M3 20h18",
  "tag" to "M3 12V4a1 1 0 0 1 1-1h8l9 9-9 9ZM7.5 7.5h.01",
  "receipt" to "M5 3h14v18l-3-2-2 2-2-2-2 2-2-2-3 2ZM9 8h6M9 12h6",
  "house" to "M4 11l8-6 8 6v9H4ZM10 20v-5h4v5",
  "heart" to "M20.8 6.6a5 5 0 0 0-8.8-3 5 5 0 0 0-8.8 3c0 5.4 8.8 11.4 8.8 11.4s8.8-6 8.8-11.4Z",
  "film" to "M5 4h14a2 2 0 0 1 2 2v12a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-12a2 2 0 0 1 2 -2ZM7 4v16M17 4v16M3 9h4M17 9h4M3 15h4M17 15h4",
  "book" to "M4 19.5A2.5 2.5 0 0 1 6.5 17H20V3H6.5A2.5 2.5 0 0 0 4 5.5ZM4 19.5A2.5 2.5 0 0 0 6.5 22H20v-5",
  "plane" to "M17.8 19.2L16 11l3.5-3.5c1.5-1.5 2-3.5 1.5-4.5-1-.5-3 0-4.5 1.5L13 8 4.8 6.2a.5.5 0 0 0-.5.1l-.8.8a.5.5 0 0 0 .1.8L9 11l-2 3H4l-1 1 3 2 2 3 1-1v-3l3-2 3.1 5.4a.5.5 0 0 0 .8.1l.8-.8a.5.5 0 0 0 .1-.5Z",
  "refund" to "M3 12a9 9 0 1 0 3-6.7M3 4v5h5",
  "transfer" to "M7 7h13l-4-4M17 17H4l4 4",
  "coin" to "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0ZM9 8h6M9 11h6M13 8c2 0 2 6-3 6l4 3",
  "lock" to "M6 11h12a2 2 0 0 1 2 2v6a2 2 0 0 1 -2 2h-12a2 2 0 0 1 -2 -2v-6a2 2 0 0 1 2 -2ZM8 11V7a4 4 0 0 1 8 0v4",
  "phone" to "M9.5 2.5h5a2.5 2.5 0 0 1 2.5 2.5v14a2.5 2.5 0 0 1 -2.5 2.5h-5a2.5 2.5 0 0 1 -2.5 -2.5v-14a2.5 2.5 0 0 1 2.5 -2.5ZM11 18.5h2",
  "gift" to "M4.5 8h15a1 1 0 0 1 1 1v2a1 1 0 0 1 -1 1h-15a1 1 0 0 1 -1 -1v-2a1 1 0 0 1 1 -1ZM5 12v8a1 1 0 0 0 1 1h12a1 1 0 0 0 1-1v-8M12 8v13M12 8C10.5 4 7 3.5 7 6s3 2 5 2Zm0 0c1.5-4 5-4.5 5-2s-3 2-5 2Z",
  "cart" to "M3 4h2.2l2.1 10.2a1.5 1.5 0 0 0 1.5 1.2h8.4a1.5 1.5 0 0 0 1.5-1.1L20.5 8H6.3M8.2 19.5a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0 -2.6 0ZM15.7 19.5a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0 -2.6 0Z",
  "close" to "M6.5 6.5l11 11M17.5 6.5l-11 11",
  "info" to "M12 10.5v6.5M12 7h.01",
  "alert" to "M12 6.5v7M12 17.5h.01",
  "camera" to "M4 8.5a2 2 0 0 1 2-2h2l1.5-2h5L16 6.5h2a2 2 0 0 1 2 2V17a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2ZM8.5 12.5a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0 -7 0Z",
  "image" to "M6 4.5h12a2.5 2.5 0 0 1 2.5 2.5v10a2.5 2.5 0 0 1 -2.5 2.5h-12a2.5 2.5 0 0 1 -2.5 -2.5v-10a2.5 2.5 0 0 1 2.5 -2.5ZM7.4 9.5a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0ZM20.5 15.5l-4.5-4.5L6 19.5",
  "search" to "M4.5 11a6.5 6.5 0 1 0 13 0a6.5 6.5 0 1 0 -13 0ZM16 16l4.5 4.5",
  "coffee" to "M4 9h12v5a5 5 0 0 1-5 5H9a5 5 0 0 1-5-5ZM16 10.5h1.5a2.5 2.5 0 0 1 0 5H16M8 3.5V6M12 3.5V6",
  "mail" to "M5 5h14a2 2 0 0 1 2 2v10a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-10a2 2 0 0 1 2 -2ZM3 7l9 6 9-6",
  "calendar" to "M5 5h14a2 2 0 0 1 2 2v12a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-12a2 2 0 0 1 2 -2ZM8 3v4M16 3v4M3 10h18",
  "arrowRight" to "M5 12h14M12 5l7 7-7 7",
  "chevronDown" to "M6 9l6 6 6-6",
  "chevronLeft" to "M15 18l-6-6 6-6",
  "sync" to "M21 12a9 9 0 0 1-15.5 6.2M3 12a9 9 0 0 1 15.5-6.2M21 4v5h-5M3 20v-5h5",
  "sun" to "M8 12a4 4 0 1 0 8 0a4 4 0 1 0 -8 0ZM12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4",
  "moon" to "M20.5 14.5A8.5 8.5 0 1 1 9.5 3.5a7 7 0 0 0 11 11Z",
)

private val PATHS = HashMap<String, Path>()

/** Parsed once per name for the app's lifetime. */
private fun glyphPath(name: String): Path? = PATHS[name] ?: GLYPHS[name]?.let { d -> PathParser().parsePathString(d).toPath().also { PATHS[name] = it } }

@Composable
fun Icon(name: String, size: Int = 22, color: Color, strokeWidth: Float = 1.8f, modifier: Modifier = Modifier) {
  if (isExtraIcon(name)) return ExtraGlyph(name, size, color, modifier)
  val path = glyphPath(name)
  Canvas(modifier.size(size.dp)) {
    scale(this.size.width / 24f, pivot = Offset.Zero) {
      if (path != null) drawPath(path, color, style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
      else drawCircle(color, 4f, Offset(12f, 12f))
    }
  }
}

@Composable
private fun ExtraGlyph(name: String, size: Int, color: Color, modifier: Modifier) {
  val d = LocalDensity.current
  // Icons ignore the user's font scale, like allowFontScaling={false}.
  val px = with(d) { size.dp.toSp() }
  val base = TextStyle(textAlign = TextAlign.Center, platformStyle = PlatformTextStyle(includeFontPadding = false), lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))
  Box(modifier.size(size.dp).clearAndSetSemantics {}, Alignment.Center) {
    if (name.startsWith("emoji:")) {
      // Emoji keep their own colours; a touch smaller so they sit like the line icons.
      BasicText(name.substring(6), style = base.copy(fontSize = px * 0.85f, lineHeight = px * 1.05f), softWrap = false)
    } else {
      val cp = symbolCodepoint(name.substring(3)) ?: return@Box
      BasicText(String(Character.toChars(cp)), style = base.copy(color = color, fontFamily = FontSymbols, fontSize = px, lineHeight = px), softWrap = false)
    }
  }
}

private val CHEST_PATHS by lazy {
  listOf("M8 20c0-6.6 5.4-12 12-12h8c6.6 0 12 5.4 12 12v2H8v-2Z", "M10 22h28a4 4 0 0 1 4 4v10a4 4 0 0 1 -4 4h-28a4 4 0 0 1 -4 -4v-10a4 4 0 0 1 4 -4Z", "M24 31v4")
    .map { PathParser().parsePathString(it).toPath() }
}

/** The Pettagam strongbox mark (brass on vault). */
@Composable
fun ChestMark(size: Int = 38, color: Color, modifier: Modifier = Modifier) = Canvas(modifier.size(size.dp)) {
  scale(this.size.width / 48f, pivot = Offset.Zero) {
    val (lid, body, key) = CHEST_PATHS
    drawPath(lid, color, style = Stroke(3f, join = StrokeJoin.Round))
    drawPath(body, color, style = Stroke(3f))
    drawCircle(color, 3f, Offset(24f, 29f))
    drawPath(key, color, style = Stroke(3f, cap = StrokeCap.Round))
  }
}

// Categories draw from one set only: Material Symbols (or an emoji the user picked).
private val SEED_ICONS by lazy { CATEGORY_CATALOG.associate { it.name.lowercase() to it.icon } }
private val GUESSES = listOf(
  Regex("food|dining") to "restaurant", Regex("grocer") to "local_grocery_store", Regex("shopping") to "shopping_bag", Regex("fuel|transport") to "local_gas_station",
  Regex("bill|utilit") to "receipt_long", Regex("rent|housing") to "home", Regex("health|medic") to "medical_services", Regex("entertain") to "movie",
  Regex("educat|school") to "school", Regex("emi|loan") to "credit_card", Regex("travel|trip") to "flight", Regex("salary") to "payments",
  Regex("interest|dividend") to "savings", Regex("refund|cashback") to "currency_exchange",
)

/**
 * A category's icon, always a Material Symbol (or the user's emoji): the one they chose → a default
 * category's own symbol → a guess from the name. Transfers aren't a category and keep the transfer arrows.
 */
fun categoryIcon(category: String?, type: String? = null, chosen: String? = null): String {
  if (type == "transfer") return "transfer"
  if (!chosen.isNullOrEmpty() && isExtraIcon(chosen)) return chosen
  val c = (category ?: "").trim().lowercase()
  SEED_ICONS[c]?.let { return it }
  val guess = GUESSES.find { it.first.containsMatchIn(c) }?.second
  return "ms:" + (guess ?: if (type == "income") "account_balance_wallet" else "receipt_long")
}
