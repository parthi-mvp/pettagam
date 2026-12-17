package com.pettagam.app.statement

import com.pettagam.app.lib.localTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FindingsTest {
  private fun day(d: Int, m: Int = 10) = localTime(2026, m, d, 12)
  private fun line(d: Int, text: String, amount: Double, credit: Boolean = false, fee: String? = null, auto: Boolean? = null) = StatementLine(day(d), text, amount, credit, fee = fee, auto = auto)
  private fun of(vararg l: StatementLine, past: List<PastPay> = emptyList()) = findings(Statement(true, "9876", l.toList(), 0.0, day(1), day(30), null), past)
  private val oldShop = PastPay("Some shop", 10.0, day(1, 6))

  @Test fun addsUpFeesByKindAndTakesOffReversals() {
    val f = of(
      line(2, "LATE PAYMENT FEE", 500.0), line(3, "FINANCE CHARGES", 120.0), line(9, "FINANCE CHARGES", 30.0),
      line(4, "IGST-VPS2631", 90.0, fee = "gst"), line(8, "FUEL SURCHARGE WAIVER", 10.0, credit = true), line(5, "SWIGGY", 300.0),
    )
    assertEquals(listOf("Late payment fee" to 500.0, "Interest" to 150.0, "GST on charges" to 90.0), f.items.map { it.title to it.amount })
    assertEquals(730.0, f.fees, 0.001)
  }

  @Test fun ordinaryNamesAreNotFees() {
    for (t in listOf("LATE NIGHT CAFE", "RENT PAYMENT RAVI", "CASH AND CARRY", "GSTAAD WATCHES", "INTEREST PAID TILL 30-SEP", "EMI 3/12 AMAZON", "SMS STORES", "ATW-416021XXXXXX4321-CHENNAI"))
      assertNull(t, feeOf(line(1, t, 100.0)))
    for (t in listOf("MIN BAL CHGS OCT", "SMS ALERT CHARGES", "ACH D RETURN CHARGES")) assertEquals(t, "bank", feeOf(line(1, t, 100.0)))
  }

  @Test fun aRepeatWithinTwoDaysIsWorthALookUnlessItCameBack() {
    val twice = arrayOf(line(5, "MYNTRA", 900.0), line(6, "MYNTRA", 900.0))
    val f = of(*twice).items.single()
    assertEquals("double" to 900.0, f.kind to f.amount)
    assertEquals(0, of(*twice, line(9, "MYNTRA", 900.0, credit = true)).items.size)
    assertEquals(0, of(line(5, "MYNTRA", 900.0), line(9, "MYNTRA", 900.0)).items.size)
    assertEquals(0, of(line(5, "TEA STALL", 20.0), line(5, "TEA STALL", 20.0)).items.size)
  }

  @Test fun autoDebitsAreComparedWithThePast() {
    val netflix = line(7, "NETFLIX COM", 649.0, auto = true)
    val up = of(netflix, past = listOf(PastPay("Netflix", 499.0, day(7, 9)), PastPay("Netflix", 199.0, day(7, 8)), oldShop)).items.single()
    assertEquals("price" to 150.0, up.kind to up.amount)
    assertEquals(0, of(netflix, past = listOf(PastPay("Netflix", 649.0, day(7, 9)), oldShop)).items.size)
    assertEquals("new", of(netflix, past = listOf(oldShop)).items.single().kind)
    assertEquals(0, of(netflix).items.size) // no history: everything would be new
    assertEquals(0, of(netflix.copy(auto = false), past = listOf(oldShop)).items.size)
  }
}
