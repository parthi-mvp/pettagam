package com.pettagam.app.screens

import com.pettagam.app.db.Db
import com.pettagam.app.db.Transaction
import com.pettagam.app.db.migrate
import com.pettagam.app.db.save
import com.pettagam.app.reports.categoryBreakdown
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class AccountFlowTest {
  private val rows = listOf(
    Transaction(id = "1", accountId = "a", type = "income", amount = 500.0, date = 1),
    Transaction(id = "2", accountId = "a", type = "expense", amount = 40.0, date = 1),
    Transaction(id = "3", accountId = "a", toAccountId = "b", type = "transfer", amount = 100.0, date = 1),
    Transaction(id = "4", accountId = "b", toAccountId = "a", type = "transfer", amount = 7.0, date = 1),
  )

  @Test fun transfersCountOnTheSideTheyTouch() {
    assertEquals(507.0 to 140.0, flowOf(rows, "a"))
    assertEquals(100.0 to 7.0, flowOf(rows.drop(2), "b"))
  }

  @Test fun categoriesCanBeOneAccountsOnly() = runBlocking {
    val db = Db.open(":memory:")
    migrate(db)
    for (t in rows + Transaction(id = "5", accountId = "b", type = "expense", amount = 9.0, date = 1)) save(db, t)
    assertEquals(40.0, categoryBreakdown(db, 0, 10, accountId = "a").sumOf { it.total }, 0.0)
    assertEquals(49.0, categoryBreakdown(db, 0, 10).sumOf { it.total }, 0.0)
  }
}
