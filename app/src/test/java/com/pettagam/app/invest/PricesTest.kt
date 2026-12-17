package com.pettagam.app.invest

import com.pettagam.app.db.Db
import com.pettagam.app.db.EntryInput
import com.pettagam.app.db.Investment
import com.pettagam.app.db.getInvestment
import com.pettagam.app.db.migrate
import com.pettagam.app.db.save
import com.pettagam.app.db.saveEntry
import com.pettagam.app.db.softDelete
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class PricesTest {
  private fun withFund(block: suspend (Db) -> Unit) = runBlocking {
    val db = Db.open(":memory:")
    migrate(db)
    save(db, Investment(id = "f", type = "mutual_fund", name = "Fund", details = """{"mfScheme":1}"""))
    saveEntry(db, getInvestment(db, "f")!!, EntryInput(kind = "buy", date = 1, amount = 40_000.0, units = 1000.0, note = null, accountId = null))
    block(db)
  }

  @Test fun aNewPriceKeepsWhatChangedMeanwhile() {
    withFund { db ->
      save(db, getInvestment(db, "f")!!.copy(name = "Renamed"))
      setPrice(db, "f", 50.0, 5)
      getInvestment(db, "f")!!.let { assertEquals(listOf("Renamed", 50_000.0), listOf(it.name, it.currentValue)) }
      setPrice(db, "f", 60.0, 6) { false } // linked to another fund by now
      assertEquals(50_000.0, getInvestment(db, "f")!!.currentValue, 0.0)
      softDelete(db, "investments", "f")
      setPrice(db, "f", 70.0, 7)
      assertEquals(1L, db.first("SELECT deleted FROM investments WHERE id = 'f'")!!["deleted"])
    }
  }

  @Test fun moneyBackWithoutUnitsClosesItOrTakesItsPart() {
    suspend fun payout(db: Db, amount: Double) = saveEntry(db, getInvestment(db, "f")!!, EntryInput(kind = "payout", date = 9, amount = amount, units = null, note = null, accountId = null))
    withFund { db -> setPrice(db, "f", 50.0, 5); payout(db, 49_000.0); assertEquals(0.0, getInvestment(db, "f")!!.currentValue, 0.0) }
    withFund { db ->
      setPrice(db, "f", 50.0, 5)
      payout(db, 10_000.0)
      assertEquals(40_000.0, getInvestment(db, "f")!!.currentValue, 0.01)
      setPrice(db, "f", 100.0, 6) // a later price doesn't change how many units went
      assertEquals(80_000.0, getInvestment(db, "f")!!.currentValue, 0.01)
    }
  }
}
