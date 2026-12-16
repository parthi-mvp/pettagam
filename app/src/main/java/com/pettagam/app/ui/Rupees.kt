package com.pettagam.app.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation

/** Typed money as it will read: "150000.5" shows as "₹1,50,000.5". The stored text stays plain digits. */
object RupeeVisual : VisualTransformation {
  override fun filter(text: AnnotatedString): TransformedText {
    val raw = text.text
    if (raw.isEmpty()) return TransformedText(text, OffsetMapping.Identity)
    val (shown, at) = groupRupees(raw)
    return TransformedText(AnnotatedString(shown), object : OffsetMapping {
      override fun originalToTransformed(offset: Int) = at[offset.coerceIn(0, raw.length)]
      override fun transformedToOriginal(offset: Int) = at.indexOfLast { it <= offset }.coerceAtLeast(0)
    })
  }
}

/** The grouped text, and for each cursor place in `raw` (0..length) its place in that text. */
internal fun groupRupees(raw: String): Pair<String, IntArray> {
  val whole = raw.indexOf('.').let { if (it < 0) raw.length else it }
  val plain = raw.take(whole).all { it.isDigit() }
  val out = StringBuilder("₹")
  val at = IntArray(raw.length + 1)
  for (i in raw.indices) {
    val left = whole - i // whole-rupee digits from here on
    if (plain && i in 1 until whole && (left == 3 || (left > 3 && left % 2 == 1))) out.append(',')
    at[i] = out.length
    out.append(raw[i])
  }
  at[raw.length] = out.length
  return out.toString() to at
}

/** What may be typed into an amount: digits and one point. */
fun amountText(s: String): String {
  var point = false
  return s.filter { c -> c.isDigit() || (c == '.' && !point).also { if (it) point = true } }
}
