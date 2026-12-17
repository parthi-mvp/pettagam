package com.pettagam.app.invest

import com.pettagam.app.db.Db
import com.pettagam.app.db.deleteEntry
import com.pettagam.app.db.deleteInvestment
import com.pettagam.app.db.getInvestment
import com.pettagam.app.db.listInvestmentEntries
import com.pettagam.app.db.listInvestments
import com.pettagam.app.db.migrate
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class KiteTest {
  private val now = System.currentTimeMillis()
  private fun stock(isin: String, units: Double, avg: Double, price: Double, name: String = isin) = KiteHolding("eq", isin, name, units, units * avg, price, now)
  private fun withDb(block: suspend (Db) -> Unit) = runBlocking { Db.open(":memory:").let { migrate(it); block(it) } }

  @Test fun countsT1AndPledgedUnitsAndJoinsFolios() {
    val eq = parseKite("eq", JSONArray("""[{"tradingsymbol":"SBIN","isin":"INE062A01020","quantity":10,"t1_quantity":5,"collateral_quantity":1,"average_price":100,"last_price":120}]"""), now).single()
    assertEquals(listOf(16.0, 1600.0, 120.0), listOf(eq.units, eq.cost, eq.price))
    val row = """{"tradingsymbol":"INF205K01NT8","fund":"F","quantity":1.5,"average_price":10,"last_price":12,"last_price_date":""}"""
    assertEquals(3.0, parseKite("mf", JSONArray("[$row,$row]"), now).single().units, 0.0)
  }

  @Test fun aRowWithoutUnitsStopsTheSync() {
    assertThrows(JSONException::class.java) { parseKite("eq", JSONArray("""[{"tradingsymbol":"SBIN","isin":"X","average_price":1}]"""), now) }
  }

  @Test fun followsBuysSellsAndHoldingsThatLeave() = withDb { db ->
    val id = "kite-AB1-INE1"
    val other = stock("INE2", 1.0, 1.0, 1.0)
    applyKite(db, "AB1", "eq", listOf(stock("INE1", 10.0, 100.0, 120.0), other), now)
    getInvestment(db, id)!!.let { assertEquals(listOf(1000.0, 1200.0, 10.0), listOf(it.investedAmount, it.currentValue, it.quantity)) }
    applyKite(db, "AB1", "eq", listOf(stock("INE1", 10.0, 100.0, 130.0), other), now) // price only
    assertEquals(1, listInvestmentEntries(db, id).size)
    assertEquals(1300.0, getInvestment(db, id)!!.currentValue, 0.0)
    applyKite(db, "AB1", "eq", listOf(stock("INE1", 20.0, 110.0, 130.0), other), now)
    assertEquals(2200.0, getInvestment(db, id)!!.investedAmount, 0.0)
    applyKite(db, "AB1", "eq", emptyList(), now) // a glitch, not a sale
    applyKite(db, "AB1", "mf", listOf(stock("INF9", 1.0, 1.0, 1.0).copy(kind = "mf")), now) // the other list
    applyKite(db, "ZZ9", "eq", listOf(stock("INE3", 1.0, 1.0, 1.0)), now) // someone else's account
    assertEquals(20.0, getInvestment(db, id)!!.quantity!!, 0.0)
    applyKite(db, "AB1", "eq", listOf(other), now)
    assertEquals(0.0, getInvestment(db, id)!!.currentValue, 0.0)
    assertEquals(2600.0, listInvestmentEntries(db, id).single { it.kind == "sell" }.amount, 0.0)
  }

  @Test fun bringingBackRestoresItsHistoryButNotEntriesRemovedBefore() = withDb { db ->
    val id = "kite-AB1-INE1"
    for (units in listOf(10.0, 20.0, 30.0)) applyKite(db, "AB1", "eq", listOf(stock("INE1", units, 100.0, 120.0)), now)
    deleteEntry(db, listInvestmentEntries(db, id).single { it.id == "$id-2" })
    deleteInvestment(db, getInvestment(db, id)!!)
    restoreKite(db, deletedKite(db).single())
    assertEquals(setOf("$id-0", "$id-1"), listInvestmentEntries(db, id).map { it.id }.toSet())
    getInvestment(db, id)!!.let { assertEquals(listOf(20.0, 2000.0, 2400.0), listOf(it.quantity, it.investedAmount, it.currentValue)) }
    assertEquals(0, deletedKite(db).size)
    applyKite(db, "AB1", "eq", listOf(stock("INE1", 30.0, 100.0, 120.0)), now) // synced again
    assertEquals(30.0, getInvestment(db, id)!!.quantity!!, 0.0)
  }

  @Test fun aDeletedHoldingStaysDeleted() = withDb { db ->
    val l = listOf(stock("INE1", 1.0, 1.0, 1.0))
    applyKite(db, "AB1", "eq", l, now)
    deleteInvestment(db, listInvestments(db).single())
    applyKite(db, "AB1", "eq", l, now)
    assertEquals(0, listInvestments(db).size)
  }
}
