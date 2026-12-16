package com.pettagam.app.ai

import com.pettagam.app.db.Db
import com.pettagam.app.db.accountBalances
import com.pettagam.app.db.getInvestment
import com.pettagam.app.db.getTransaction
import com.pettagam.app.db.int
import com.pettagam.app.db.listAccounts
import com.pettagam.app.db.listInvestments
import com.pettagam.app.db.migrate
import com.pettagam.app.sync.mergeIn
import com.pettagam.app.sync.sealedOf
import com.pettagam.app.sync.unlockBackupFile
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale

/** Entries the assistant prepares: never written by it, written once by Save, and taken back whole by Undo. */
class DraftsTest {
  private val now = SimpleDateFormat("yyyy-MM-dd HH", Locale.ENGLISH).parse("2026-12-16 21")!!.time

  private fun withData(block: suspend (Db) -> Unit) = runBlocking {
    val db = Db.open(":memory:")
    migrate(db)
    mergeIn(db, unlockBackupFile(sealedOf(JSONObject(javaClass.classLoader!!.getResource("expo-backup.json")!!.readText())), "test-password-123"))
    block(db)
  }

  private suspend fun rows(db: Db) = listOf("transactions", "investment_entries").map { db.first("SELECT COUNT(*) AS n FROM $it WHERE deleted = 0")!!.int("n")!! }
  private fun args(vararg p: Pair<String, Any>) = JSONObject().apply { p.forEach { put(it.first, it.second) } }

  @Test fun preparingWritesNothing() = withData { db ->
    val before = rows(db)
    val l = Lookups(db, false, false, now)
    val r = JSONObject(l.run("prepare_transaction", args("type" to "expense", "amount" to 450, "account" to "HDFC Savings", "category" to "Food & Dining", "merchant" to "Swiggy")))
    assertTrue(r.toString(), r.getBoolean("prepared"))
    assertEquals(before, rows(db))
    assertEquals("new", l.drafts.single().status)
  }

  @Test fun saveOnceThenUndo() = withData { db ->
    val before = rows(db)
    val balances = accountBalances(db)
    val d = draftTransaction(db, args("type" to "expense", "amount" to 450.5, "account" to "hdfc savings", "merchant" to "Swiggy", "date" to "2026-12-14"), now)
    saveDraft(db, d)
    saveDraft(db, d) // a double tap
    assertEquals(before[0] + 1, rows(db)[0])
    assertEquals(balances[d.accountId]!! - 450.5, accountBalances(db)[d.accountId]!!, 0.001)
    assertEquals("Swiggy", getTransaction(db, d.id)!!.merchant)
    undoDraft(db, d)
    assertEquals(before, rows(db))
    assertEquals(balances[d.accountId]!!, accountBalances(db)[d.accountId]!!, 0.001)
    assertEquals(d, draftOf(d.toJson()))
  }

  @Test fun moneyIntoAnInvestmentMovesBothSides() = withData { db ->
    val before = rows(db)
    val balances = accountBalances(db)
    val ppf = listInvestments(db).first { it.type == "ppf" }
    val d = draftInvestmentEntry(db, args("investment" to ppf.name, "kind" to "contribution", "amount" to 5000, "account" to "HDFC Savings"), now)
    assertEquals("HDFC Savings" to ppf.name, d.route)
    saveDraft(db, d)
    saveDraft(db, d)
    assertEquals(before.map { it + 1 }, rows(db))
    assertEquals(balances[d.accountId]!! - 5000, accountBalances(db)[d.accountId]!!, 0.001)
    assertEquals("a transfer, not spending", "transfer", getTransaction(db, "inv-${d.id}")!!.type)
    assertTrue(getInvestment(db, ppf.id)!!.investedAmount >= ppf.investedAmount + 4999)
    undoDraft(db, d)
    assertEquals(before, rows(db))
    assertEquals(balances[d.accountId]!!, accountBalances(db)[d.accountId]!!, 0.001)
  }

  @Test fun unclearOrWrongGoesBackToTheModel() = withData { db ->
    val l = Lookups(db, false, false, now)
    val chit = listInvestments(db).first { it.type == "chit" }.name
    val gold = listInvestments(db).first { it.type == "gold" }.name
    for ((tool, a) in listOf(
      "prepare_transaction" to args("type" to "expense", "amount" to 100),
      "prepare_transaction" to args("type" to "expense", "amount" to -5, "account" to "Cash"),
      "prepare_transaction" to args("type" to "expense", "amount" to 100, "account" to "Nowhere Bank"),
      "prepare_transaction" to args("type" to "transfer", "amount" to 100, "account" to "Cash", "to_account" to "Cash"),
      "prepare_transaction" to args("type" to "expense", "amount" to 100, "account" to "Cash", "category" to "Salary"),
      "prepare_investment_entry" to args("investment" to chit, "kind" to "contribution", "amount" to 100),
      "prepare_investment_entry" to args("investment" to gold, "kind" to "sell", "amount" to 100),
    )) assertTrue(a.toString(), JSONObject(l.run(tool, a)).has("error"))
    assertTrue(l.drafts.isEmpty())
  }

  @Test fun repeatsAreFlaggedAndCorrectionsReplace() = withData { db ->
    val t = db.first("SELECT amount, date, account_id FROM transactions WHERE deleted = 0 AND type = 'expense' ORDER BY date DESC LIMIT 1")!!
    val name = listAccounts(db).first { it.id == t["account_id"] }.name
    val day = SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH).format(java.util.Date(t["date"] as Long))
    val l = Lookups(db, false, false, now)
    l.run("prepare_transaction", args("type" to "expense", "amount" to t["amount"]!!, "account" to name, "date" to day))
    assertTrue(l.drafts.single().duplicate)
    l.run("prepare_transaction", args("type" to "expense", "amount" to 77.77, "account" to name, "corrects_previous" to true))
    assertEquals(77.77, l.drafts.single().amount, 0.0)
    assertFalse(l.drafts.single().duplicate)
    assertFalse("only within this answer", l.correctsEarlier)
    assertNull(getTransaction(db, l.drafts.single().id))
  }
}
