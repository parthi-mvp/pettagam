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
    val d = draftTransaction(db, args("type" to "expense", "amount" to 450.5, "account" to "hdfc savings", "merchant" to "Swiggy", "date" to "2026-12-14", "category" to "Food & Dining"), now)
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
    l.run("prepare_transaction", args("type" to "expense", "amount" to t["amount"]!!, "account" to name, "date" to day, "asked" to true))
    assertTrue(l.drafts.single().duplicate)
    l.run("prepare_transaction", args("type" to "expense", "amount" to 77.77, "account" to name, "corrects" to 1))
    assertEquals(77.77, l.drafts.single().amount, 0.0)
    assertFalse(l.drafts.single().duplicate)
    assertTrue("only within this answer", l.replaced.isEmpty())
    assertNull(getTransaction(db, l.drafts.single().id))
  }

  @Test fun aNewFdIsCreatedOnceAndUndoneWhole() = withData { db ->
    val before = rows(db)
    val count = listInvestments(db).size
    val balances = accountBalances(db)
    val l = Lookups(db, false, false, now)
    val r = JSONObject(l.run("prepare_new_investment", args("type" to "fd", "amount" to 100000, "institution" to "HDFC Bank", "interest_rate" to 7.1, "start_date" to "2026-12-10", "tenure_months" to 12, "account" to "HDFC Savings")))
    assertEquals("2027-12-10", r.getString("matures"))
    assertEquals("100000 at 7.1% for a year, compounded quarterly", 107291.0, r.getLong("estimated_at_maturity").toDouble(), 25.0)
    assertFalse(r.has("not_set"))
    assertEquals("nothing written yet", count, listInvestments(db).size)
    val d = l.drafts.single()
    assertEquals(d, draftOf(d.toJson()))
    assertEquals("HDFC Savings" to "HDFC Bank Fixed Deposit", d.route)
    saveDraft(db, d)
    saveDraft(db, d)
    assertEquals(count + 1, listInvestments(db).size)
    assertEquals(before.map { it + 1 }, rows(db))
    val inv = getInvestment(db, d.id)!!
    assertEquals(listOf("fd", 100000.0, 7.1), listOf(inv.type, inv.investedAmount, inv.interestRate))
    assertTrue("grows from its rate", inv.currentValue in 100000.0..100400.0)
    assertEquals(balances[d.accountId]!! - 100000, accountBalances(db)[d.accountId]!!, 0.001)
    undoDraft(db, d)
    assertEquals(before, rows(db))
    assertEquals(count, listInvestments(db).size)
    assertEquals(balances[d.accountId]!!, accountBalances(db)[d.accountId]!!, 0.001)
  }

  @Test fun newInvestmentsSayWhatIsMissingAndRefuseNonsense() = withData { db ->
    val l = Lookups(db, false, false, now)
    val wanted = "bank or company, interest rate, how long it runs, account paid from"
    assertTrue("sent back to ask first", JSONObject(l.run("prepare_new_investment", args("type" to "fd", "amount" to 50000))).getString("error").contains(wanted))
    assertTrue(l.drafts.isEmpty())
    val bare = JSONObject(l.run("prepare_new_investment", args("type" to "fd", "amount" to 50000, "asked" to true)))
    assertEquals(wanted, bare.getString("not_set"))
    assertEquals(wanted, l.drafts.single().missing.joinToString(", "))
    assertTrue("a fund needs its name", JSONObject(l.run("prepare_new_investment", args("type" to "mutual_fund", "amount" to 500, "asked" to true))).getString("error").startsWith("Required"))
    val sip = draftNewInvestment(db, args("type" to "mutual_fund", "amount" to 5000, "name" to "Nifty 50 Index", "regular_amount" to 5000, "start_date" to "2026-12-05", "asked" to true), now)
    assertEquals("5 January, the next one after today", "2027-01-05", SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH).format(java.util.Date(sip.create!!.next!!)))
    for (a in listOf(
      args("type" to "chit", "amount" to 100), args("type" to "fd", "amount" to 100, "interest_rate" to 710), args("type" to "fd", "amount" to 0),
      args("type" to "fd", "amount" to 100, "start_date" to "2026-12-01", "maturity_date" to "2026-11-01"), args("type" to "fd", "amount" to 100, "account" to "Nowhere"),
    )) assertTrue(a.toString(), JSONObject(l.run("prepare_new_investment", a)).has("error"))
  }

  private suspend fun live(db: Db, t: String) = db.first("SELECT COUNT(*) AS n FROM $t WHERE deleted = 0")!!.int("n")!!

  @Test fun askingComesBeforeGuessing() = withData { db ->
    val l = Lookups(db, false, false, now)
    fun err(r: String) = JSONObject(r).optString("error")
    // Required: never prepared without it, asked or not.
    assertTrue(err(l.run("prepare_account", args("type" to "bank", "asked" to true))).startsWith("Required"))
    assertTrue(err(l.run("prepare_budget", args("amount" to 5000, "asked" to true))).startsWith("Required"))
    assertTrue(err(l.run("prepare_goal", args("amount" to 5000, "asked" to true))).startsWith("Required"))
    // Recommended: asked for once, together.
    val card = args("type" to "credit_card", "institution" to "ICICI")
    assertTrue(err(l.run("prepare_account", card)).contains("amount owed now, last 4 digits (to match bank SMS), credit limit, statement day, payment due day"))
    assertTrue(err(l.run("prepare_goal", args("name" to "Bike", "amount" to 90000))).contains("by when, saved so far"))
    assertTrue("what was it for?", err(l.run("prepare_transaction", args("type" to "expense", "amount" to 90, "account" to "Cash"))).contains("category"))
    assertTrue(l.drafts.isEmpty())
    assertTrue(JSONObject(l.run("prepare_account", card.put("asked", true))).getBoolean("prepared"))
  }

  @Test fun accountBudgetAndGoalSaveOnceAndUndo() = withData { db ->
    val before = listOf("accounts", "budgets", "goals").map { live(db, it) }
    val a = draftAccount(db, args("type" to "bank", "institution" to "sbi", "balance" to 25000, "last4" to "1234", "network" to "RuPay"), now)
    val g = draftGoal(db, args("name" to "Bike", "amount" to 90000, "target_date" to "2027-06-30", "saved_so_far" to 10000), now)
    val b = draftBudget(db, args("category" to "Travel", "amount" to 3000), now)
    for (d in listOf(a, g, b)) {
      assertEquals(d, draftOf(d.toJson()))
      saveDraft(db, d)
      saveDraft(db, d)
    }
    assertEquals(before.map { it + 1 }, listOf("accounts", "budgets", "goals").map { live(db, it) })
    val acc = listAccounts(db).first { it.id == a.id }
    assertEquals(listOf("sbi Savings", "State Bank of India", "1234", 25000.0, "rupay"), listOf(acc.name, acc.institution, acc.last4, accountBalances(db)[a.id], acc.network))
    for (d in listOf(a, g, b)) undoDraft(db, d)
    assertEquals(before, listOf("accounts", "budgets", "goals").map { live(db, it) })
  }

  @Test fun anExistingBudgetIsChangedNotDoubled() = withData { db ->
    val before = live(db, "budgets")
    val d = draftBudget(db, args("category" to "Groceries", "amount" to 15500), now)
    assertEquals("14000", d.fields["was"])
    saveDraft(db, d)
    suspend fun amount() = db.first("SELECT b.amount AS n FROM budgets b JOIN categories c ON c.id = b.category_id WHERE b.deleted = 0 AND c.name = 'Groceries'")!!["n"] as Double
    assertEquals(15500.0, amount(), 0.0)
    assertEquals(before, live(db, "budgets"))
    undoDraft(db, d)
    assertEquals(14000.0, amount(), 0.0)
    val all = draftBudget(db, args("overall" to true, "amount" to 80000), now)
    assertEquals("All spending" to "75000", all.title to all.fields["was"])
  }

  @Test fun recordsRefuseNonsense() = withData { db ->
    val l = Lookups(db, false, false, now)
    for ((t, a) in listOf(
      "prepare_account" to args("type" to "bank", "institution" to "SBI", "last4" to "12ab"), "prepare_account" to args("type" to "credit_card", "institution" to "SBI", "due_day" to 45),
      "prepare_account" to args("type" to "swiss_vault"), "prepare_budget" to args("category" to "Salary", "amount" to 10), "prepare_goal" to args("name" to "Past", "amount" to 10, "target_date" to "2020-01-01"),
    )) assertTrue(a.toString(), JSONObject(l.run(t, a.put("asked", true))).has("error"))
    assertTrue(l.drafts.isEmpty())
  }

  @Test fun twoCorrectionsEachReplaceTheirOwn() = withData { db ->
    val name = listAccounts(db).first().name
    fun entry(amount: Int, vararg more: Pair<String, Any>) = args("type" to "expense", "amount" to amount, "account" to name, "asked" to true, *more)
    val first = Lookups(db, false, false, now)
    first.run("prepare_transaction", entry(100)); first.run("prepare_transaction", entry(200))
    val l = Lookups(db, false, false, now, earlier = first.drafts)
    l.run("prepare_transaction", entry(110, "corrects" to 1)); l.run("prepare_transaction", entry(210, "corrects" to 2))
    assertEquals(first.drafts.map { it.id }.toSet(), l.replaced)
    assertEquals(listOf(110.0, 210.0), l.drafts.map { it.amount })
    l.run("prepare_transaction", entry(115, "corrects" to 3))
    assertEquals(listOf(210.0, 115.0), l.drafts.map { it.amount })
    assertTrue(JSONObject(l.run("prepare_transaction", entry(1, "corrects" to 9))).has("error"))
  }

  @Test fun paymentsWithoutUnitsShareTheTotal() = withData { db ->
    val l = Lookups(db, false, false, now)
    l.run("prepare_new_investment", args("type" to "mutual_fund", "name" to "Fund Z", "amount" to 3000, "units" to 30, "asked" to true,
      "payments" to org.json.JSONArray("""[{"date":"2026-10-01","amount":1000},{"date":"2026-11-01","amount":2000}]""")))
    val d = l.drafts.single()
    saveDraft(db, d)
    assertEquals(listOf(10.0, 20.0), com.pettagam.app.db.listInvestmentEntries(db, d.id).sortedBy { it.date }.map { it.units })
    assertEquals(30.0, com.pettagam.app.db.getInvestment(db, d.id)!!.quantity!!, 0.001)
  }

  @Test fun aKeyBelongsToItsAddress() {
    assertEquals(keyName("https://api.openai.com/v1"), keyName(" https://API.openai.com/v1/ "))
    assertFalse(keyName("https://api.openai.com/v1") == keyName("https://openrouter.ai/api/v1"))
  }
}
