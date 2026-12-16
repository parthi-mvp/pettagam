package com.pettagam.app.components

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.caverock.androidsvg.SVG
import com.pettagam.app.App
import com.pettagam.app.catalog.Bank
import com.pettagam.app.catalog.matchBank
import com.pettagam.app.theme.hex
import com.pettagam.app.theme.theme
import com.pettagam.app.ui.IconTile
import com.pettagam.app.ui.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

// Which banks ship a logo (assets/banks/<id>.svg), listed once.
private val LOGO_IDS: Set<String> by lazy { (App.ctx.assets.list("banks") ?: emptyArray()).filter { it.endsWith(".svg") }.map { it.removeSuffix(".svg") }.toSet() }

// Rendered once per logo and pixel size for the app's lifetime: the bank sheet (70+ rows) opens fast.
private val BITMAPS = ConcurrentHashMap<String, ImageBitmap>()

private fun renderLogo(id: String, px: Int): ImageBitmap? = BITMAPS["$id@$px"] ?: runCatching {
  val svg = App.ctx.assets.open("banks/$id.svg").use { SVG.getFromInputStream(it) }
  svg.setDocumentWidth(px.toFloat())
  svg.setDocumentHeight(px.toFloat())
  val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
  svg.renderToCanvas(AndroidCanvas(bmp))
  bmp.asImageBitmap()
}.getOrNull()?.also { BITMAPS["$id@$px"] = it }

/**
 * A bank's mark in a square tile: its logo on white (logos are drawn for white, so this holds in
 * dark mode too), else its short name on its brand colour, else `fallback` as a plain icon tile.
 * `institution`: free text to match when `bank` isn't known ("HDFC", "State Bank").
 */
@Composable
fun BankLogo(bank: Bank? = null, institution: String? = null, fallback: String = "bank", size: Int = 36) {
  val b = bank ?: matchBank(institution)
  val shape = RoundedCornerShape((size * 0.28f).dp)
  if (b == null) return IconTile(fallback, size = size)
  if (b.id in LOGO_IDS) {
    val inner = size * 0.76f
    val px = with(LocalDensity.current) { inner.dp.toPx() }.roundToInt().coerceAtLeast(1)
    val bmp by produceState(BITMAPS["${b.id}@$px"], b.id, px) { if (value == null) value = withContext(Dispatchers.Default) { renderLogo(b.id, px) } }
    Box(Modifier.size(size.dp).background(Color.White, shape).border(1.dp, theme.line, shape).semantics { contentDescription = b.name }, Alignment.Center) {
      bmp?.let { Image(it, null, Modifier.size(inner.dp)) }
    }
    return
  }
  Box(Modifier.size(size.dp).background(hex(b.color), shape).semantics { contentDescription = b.name }, Alignment.Center) {
    Text(b.short, weight = 600, color = Color.White, px = size * if (b.short.length > 3) 0.24f else 0.3f, maxLines = 1)
  }
}
