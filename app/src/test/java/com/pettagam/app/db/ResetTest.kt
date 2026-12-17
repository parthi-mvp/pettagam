package com.pettagam.app.db

import com.pettagam.app.sync.pendingCount
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ResetTest {
  @Test fun clearsOneAccountAndUndoBringsItBack() = runBlocking {
    val db = Db.open(":memory:")
    migrate(db)
    for (id in listOf("a", "b")) save(db, Account(id = id, name = id, type = "bank", openingBalance = 1000.0))
    save(db, Transaction(id = "1", accountId = "a", type = "expense", amount = 100.0, date = 1))
    save(db, Transaction(id = "2", accountId = "b", toAccountId = "a", type = "transfer", amount = 50.0, date = 1))
    save(db, Transaction(id = "3", accountId = "b", type = "expense", amount = 10.0, date = 1))
    val before = accountBalances(db)

    val e = accountEntries(db, "a")
    assertEquals(Triple(listOf("1"), listOf("2"), listOf("b")), Triple(e.own, e.transfers, e.others))

    val pending = pendingCount(db)
    val undo = resetAccount(db, "a", e.own + e.transfers, 500.0, 2)
    assertEquals(mapOf("a" to 500.0, "b" to 990.0), accountBalances(db))
    assertEquals(2L, getAccount(db, "a")!!.openingDate)
    undo()
    assertEquals(null, getAccount(db, "a")!!.openingDate)
    assertEquals(before, accountBalances(db))
    assertTrue(pendingCount(db) >= pending)

    resetAccount(db, "a", e.own, 500.0, null) // transfers kept
    assertEquals(mapOf("a" to 550.0, "b" to 940.0), accountBalances(db))
  }

  @Test fun entriesBeforeTheOpeningDateDoNotCount() = runBlocking {
    val db = Db.open(":memory:")
    migrate(db)
    save(db, Account(id = "bank", name = "bank", type = "bank", openingBalance = 10000.0, openingDate = 100))
    save(db, Account(id = "card", name = "card", type = "credit_card", openingBalance = 5000.0, openingDate = 50))
    save(db, Transaction(accountId = "bank", toAccountId = "card", type = "transfer", amount = 5000.0, date = 70)) // after the statement, before the bank's start
    save(db, Transaction(accountId = "card", type = "expense", amount = 300.0, date = 49))
    save(db, Transaction(accountId = "bank", type = "expense", amount = 200.0, date = 100)) // the day itself counts
    assertEquals(mapOf("bank" to 9800.0, "card" to 0.0), accountBalances(db))
    assertEquals(1 to 1, entriesBefore(db, "bank", 100) to entriesBefore(db, "card", 50))
    save(db, getAccount(db, "card")!!.copy(openingDate = null))
    assertEquals(300.0, accountBalances(db)["card"]!!, 0.0)
  }
}
