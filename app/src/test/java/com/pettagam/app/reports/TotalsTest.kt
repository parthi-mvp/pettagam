package com.pettagam.app.reports

import com.pettagam.app.db.Account
import com.pettagam.app.db.Db
import com.pettagam.app.db.Investment
import com.pettagam.app.db.Transaction
import com.pettagam.app.db.accountBalances
import com.pettagam.app.db.migrate
import com.pettagam.app.db.save
import com.pettagam.app.lib.localTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class TotalsTest {
  private fun at(d: Int) = localTime(2026, 10, d, 12)

  @Test fun aCardStatementIsSpendingLessRefundsNotLessTheBillPaid() = runBlocking {
    val db = Db.open(":memory:")
    migrate(db)
    save(db, Account(id = "c", name = "c", type = "credit_card", billingDay = 30))
    save(db, Transaction(accountId = "c", type = "expense", amount = 20_000.0, date = at(5)))
    save(db, Transaction(accountId = "c", type = "expense", amount = 1_000.0, date = at(6)))
    save(db, Transaction(accountId = "c", type = "income", amount = 20_000.0, date = at(8), merchant = "Amazon", note = "refunded by AMAZON"))
    save(db, Transaction(accountId = "c", type = "income", amount = 500.0, date = at(9), merchant = "Card bill payment"))
    assertEquals(1_000.0, cardStatements(db, localTime(2026, 11, 10)).single().last!!.total, 0.0)
  }

  @Test fun aWonChitIsNoLossAndALoanKeepsItsInterest() = runBlocking {
    val db = Db.open(":memory:")
    migrate(db)
    save(db, Investment(type = "chit", name = "Chit", investedAmount = 50_000.0, currentValue = 0.0))
    netWorth(db).let { assertEquals(it.investments, it.invested, 0.0) }
    save(db, Account(id = "b", name = "b", type = "bank"))
    save(db, Account(id = "l", name = "l", type = "loan", openingBalance = 1_000_000.0, interestRate = 9.0))
    save(db, Transaction(accountId = "b", toAccountId = "l", type = "transfer", amount = 10_000.0, date = at(5)))
    assertEquals(mapOf("b" to -10_000.0, "l" to 997_500.0), accountBalances(db))
  }
}
