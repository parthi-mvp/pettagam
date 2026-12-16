package com.pettagam.app.lib

import kotlin.math.max
import kotlin.math.min

/** A block's place in a map, as fractions of its width and height. */
data class Block(val x: Float, val y: Float, val w: Float, val h: Float)

/**
 * Squarified treemap: blocks whose areas are in proportion to `values` (biggest first), kept as near square as they
 * go. `aspect` = width / height of the space. Each value counts as at least 3% so nothing is too small to tap.
 */
fun treemap(values: List<Double>, aspect: Float): List<Block> {
  if (values.isEmpty()) return emptyList()
  val total = values.sumOf { max(it, 0.0) }
  val floored = values.map { if (total > 0) max(it, total * 0.03) else 1.0 }
  val scale = aspect / floored.sum() // areas in a space `aspect` wide and 1 high
  val areas = floored.map { it * scale }
  val out = mutableListOf<Block>()
  var x = 0.0; var y = 0.0; var w = aspect.toDouble(); var h = 1.0
  var i = 0
  while (i < areas.size) {
    val side = min(w, h)
    // Grow the row along the shorter side while its worst block keeps getting squarer.
    fun worst(n: Int): Double { val row = areas.subList(i, i + n); val s = row.sum(); return row.maxOf { max(side * side * it / (s * s), s * s / (side * side * it)) } }
    var n = 1
    while (i + n < areas.size && worst(n + 1) <= worst(n)) n++
    val row = areas.subList(i, i + n)
    val thick = row.sum() / side
    var at = 0.0
    for (a in row) {
      val len = a / thick
      out += if (w >= h) Block((x / aspect).toFloat(), (y + at).toFloat(), (thick / aspect).toFloat(), len.toFloat())
      else Block(((x + at) / aspect).toFloat(), y.toFloat(), (len / aspect).toFloat(), thick.toFloat())
      at += len
    }
    if (w >= h) { x += thick; w -= thick } else { y += thick; h -= thick }
    i += n
  }
  return out
}
