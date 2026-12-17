package com.pettagam.app.components

import org.junit.Assert.assertEquals
import org.junit.Test

class MonthDialTest {
  @Test fun cellsLightWithSpending() {
    assertEquals(0, litCells(0.0, 5000.0))
    assertEquals(0, litCells(1e-10, 5000.0)) // left over from subtracting running totals
    assertEquals(1, litCells(1.0, 50000.0)) // any spending shows
    assertEquals(3, litCells(1250.0, 5000.0))
    assertEquals(5, litCells(5000.0, 5000.0))
  }
}
