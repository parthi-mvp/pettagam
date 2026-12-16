package com.pettagam.app.lib

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TreemapTest {
  @Test fun fillsTheSpaceInProportionWithoutOverlap() {
    for (aspect in listOf(1.7f, 0.6f)) for (v in listOf(listOf(5.0), listOf(58.0, 14.0, 11.0, 6.0, 5.0, 4.0, 3.0), List(12) { 1.0 })) {
      val b = treemap(v, aspect)
      assertEquals(v.size, b.size)
      assertEquals(1.0, b.sumOf { (it.w * it.h).toDouble() }, 1e-3)
      assertTrue(b.all { it.x >= -1e-4 && it.y >= -1e-4 && it.x + it.w <= 1.0001 && it.y + it.h <= 1.0001 })
      for (i in b.indices) for (j in 0 until i) {
        val p = b[i]; val q = b[j]
        assertTrue("$i/$j overlap", p.x + p.w <= q.x + 1e-4 || q.x + q.w <= p.x + 1e-4 || p.y + p.h <= q.y + 1e-4 || q.y + q.h <= p.y + 1e-4)
      }
    }
    val b = treemap(listOf(60.0, 40.0), 1.5f)
    assertEquals(1.5, (b[0].w * b[0].h / (b[1].w * b[1].h)).toDouble(), 1e-3)
  }

  @Test fun tinyAndZeroValuesStayTappable() {
    val b = treemap(listOf(1000.0, 1.0, 0.0), 1.5f)
    assertTrue(b.all { it.w * it.h > 0.02 })
    assertEquals(2, treemap(listOf(0.0, 0.0), 1f).size)
    assertTrue(treemap(emptyList(), 1f).isEmpty())
  }
}
