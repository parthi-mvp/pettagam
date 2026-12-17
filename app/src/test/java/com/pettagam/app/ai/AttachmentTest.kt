package com.pettagam.app.ai

import com.pettagam.app.db.Db
import com.pettagam.app.db.listAccounts
import com.pettagam.app.db.migrate
import com.pettagam.app.lib.toInputDate
import com.pettagam.app.db.getInvestment
import com.pettagam.app.db.hasKnownValue
import com.pettagam.app.db.holdingOf
import com.pettagam.app.db.listInvestmentEntries
import com.pettagam.app.lib.CashFlow
import com.pettagam.app.lib.Flow
import com.pettagam.app.lib.dueDates
import com.pettagam.app.lib.nextDue
import com.pettagam.app.lib.parseDetails
import com.pettagam.app.lib.returnIfKept
import com.pettagam.app.lib.totalPayments
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale

class AttachmentTest {
  private val now = SimpleDateFormat("yyyy-MM-dd HH", Locale.ENGLISH).parse("2026-12-16 21")!!.time
  private fun args(vararg p: Pair<String, Any>) = JSONObject().apply { p.forEach { put(it.first, it.second) } }
  private fun withDb(block: suspend (Db) -> Unit) = runBlocking { val db = Db.open(":memory:"); migrate(db); block(db) }

  @Test fun numbersThatNameSomeoneAreMaskedAndFiguresStay() {
    assertEquals(
      "A/c XX1234 card XX4444 Aadhaar XX0123 ph XX3210 PAN # mail # Deposit 1,00,000.00 on 14-11-2026 or 2026-11-14, 250000000.50 units 1523.456 qty 100 250 1200",
      maskDocument("A/c 50100012341234 card 1111 2222 3333 4444 Aadhaar 2345 6789 0123 ph 98765 43210 PAN ABCDE1234F mail ravi@gmail.com Deposit 1,00,000.00 on 14-11-2026 or 2026-11-14, 250000000.50 units 1523.456 qty 100 250 1200"),
    )
  }

  @Test fun filesGoWithTheQuestionToEitherProvider() {
    val m = JSONObject().put("role", "user").put("content", withFiles("Add this", listOf(Attachment("fd.pdf", "Deposit 1,00,000.00"), Attachment("Photo", null, listOf("QUJD", "REVG")))))
    assertEquals(listOf("text", "text", "image_url", "image_url", "text"), m.getJSONArray("content").mapObjects { it.getString("type") })
    val c = toClaude(JSONObject().put("messages", JSONArray().put(m)), "claude-opus-5-5").getJSONArray("messages").getJSONObject(0).getJSONArray("content").mapObjects { it }
    assertEquals(listOf("text", "text", "image", "image", "text"), c.map { it.getString("type") })
    assertEquals("Add this", c.last().getString("text"))
    assertTrue("says it was cut", withFiles("x", listOf(Attachment("a.txt", "1 ".repeat(40_000)))).getJSONObject(0).getString("text").contains("Cut here"))
  }

  @Test fun picturesAreCopiedOutInOrder() = runBlocking {
    val text = textOf(listOf(Attachment("a", null, listOf("one", "two")), Attachment("b", "three"))) { m -> m[1].image!!.substringAfter("base64,").also { if (it == "one") delay(30) } }
    assertEquals("one\ntwo\nthree", text)
  }

  @Test fun aDocumentCanHoldManyInvestmentsAndNothingIsAskedFirst() = withDb { db ->
    val fund = { i: Int -> args("type" to "mutual_fund", "name" to "Fund $i", "amount" to 1000 * i) }
    val typed = Lookups(db, false, false, now)
    assertTrue("typed by hand, it asks", typed.run("prepare_new_investment", fund(1)).contains("Recommended"))
    assertTrue(typed.run("open_statement", args()).contains("No file"))
    val l = Lookups(db, false, false, now, files = true, justAttached = true)
    for (i in 1..30) assertTrue(JSONObject(l.run("prepare_new_investment", fund(i))).getBoolean("prepared"))
    assertTrue(l.run("prepare_new_investment", fund(31)).contains("At most 30"))
    assertTrue("what's missing is on the card", l.drafts.all { it.missing.isNotEmpty() })
  }

  @Test fun aPrintedBalanceStartsTheAccountTheDayAfter() = withDb { db ->
    val d = draftAccount(db, args("type" to "bank", "institution" to "Indian Bank", "balance" to 5000, "balance_date" to "2026-10-31", "asked" to true), now)
    saveDraft(db, draftOf(d.toJson()))
    assertEquals("01/11/2026", toInputDate(listAccounts(db).single().openingDate))
    assertNull("today's balance counts from now", draftAccount(db, args("type" to "bank", "institution" to "SBI", "balance" to 5000, "balance_date" to "2026-12-16", "asked" to true), now).fields["since"])
  }

  /** An invented policy: 8 yearly premiums, 5 of them paid (with a little tax at first), and a benefit in year 16. */
  @Test fun aPolicyComesInWithItsPaymentsAndWhatItPays() = withDb { db ->
    fun paid(d: String, n: Int) = args("date" to d, "amount" to n)
    val a = args(
      "type" to "lic", "name" to "Demo Life Plus", "institution" to "Demo Life", "amount" to 999, "regular_amount" to 200000, "regular_every_months" to 12, "next_date" to "2027-03-26",
      "last_payment_date" to "2029-03-26", "maturity_date" to "2038-03-26", "maturity_amount" to 3270900,
      "payments" to JSONArray(listOf(paid("2026-03-26", 200000), paid("2025-03-23", 204500), paid("2024-03-11", 204500), paid("2023-03-26", 204500), paid("2022-03-26", 209000))),
      "details" to JSONArray(listOf(args("label" to "Policy number", "value" to "12345678"), args("label" to "Life cover", "value" to "₹24,80,000"), args("label" to "", "value" to "x"))),
    )
    val l = Lookups(db, false, false, now, files = true, justAttached = true)
    assertTrue(l.run("prepare_new_investment", a).contains("5 payments"))
    val d = draftOf(l.drafts.single().toJson())
    assertEquals("the app adds it up, not the AI", 1022500.0, d.amount, 0.0)
    assertTrue(d.missing.isEmpty())
    saveDraft(db, d)
    saveDraft(db, d)
    val inv = getInvestment(db, d.id)!!
    val entries = listInvestmentEntries(db, d.id).sortedBy { it.date }
    assertEquals(listOf("26/03/2022" to 209000.0, "26/03/2023" to 204500.0, "11/03/2024" to 204500.0, "23/03/2025" to 204500.0, "26/03/2026" to 200000.0), entries.map { toInputDate(it.date) to it.amount })
    assertEquals(1022500.0, inv.investedAmount, 0.0)
    val p = parseDetails(inv)
    assertEquals(listOf("Policy number" to "12345678", "Life cover" to "₹24,80,000"), p.info)
    assertEquals(3270900.0, p.maturityAmount!!, 0.0)
    val s = p.schedule!!
    assertEquals(listOf("26/03/2027", "26/03/2028", "26/03/2029"), dueDates(s, now, inv.maturityDate!!).map(::toInputDate))
    assertEquals(8, totalPayments(s, inv.startDate!!))
    assertNull("nothing to remind of after the last", nextDue(s, s.last!! + 86_400_000L))
    val kept = returnIfKept(entries.map { Flow(it.kind, it.date, it.amount) }, dueDates(s, now, inv.maturityDate!! - 1).map { CashFlow(s.amount, it) }, p.maturityAmount!!, inv.maturityDate!!)!!
    assertEquals(0.0577, kept, 0.0015)
    undoDraft(db, d)
    assertTrue(listInvestmentEntries(db, d.id).isEmpty())
    assertTrue("only payments already made", l.run("prepare_new_investment", args("type" to "lic", "name" to "x", "amount" to 1, "payments" to JSONArray(listOf(paid("2027-03-26", 5))))).contains("already made"))
  }

  /** An invented policy that pays a benefit every year while premiums are still being paid. */
  @Test fun aPolicyThatPaysOutKeepsPremiumsAndPayoutsApart() = withDb { db ->
    fun row(d: String, n: Double) = args("date" to d, "amount" to n)
    val a = args(
      "type" to "lic", "name" to "Demo Jeevan", "institution" to "Demo Life", "amount" to 1, "regular_amount" to 300000, "regular_every_months" to 12, "start_date" to "2023-10-07", "next_date" to "2027-10-07",
      "regular_payments_in_all" to 15, "maturity_date" to "2091-10-07",
      "payments" to JSONArray(listOf(row("2023-10-07", 313500.0), row("2024-10-03", 306750.0), row("2025-10-06", 300000.0), row("2026-10-03", 300000.0))),
      "payouts" to JSONArray(listOf(row("2026-10-07", 183366.61), row("2025-10-07", 183366.61))),
    )
    val l = Lookups(db, false, false, now, files = true, justAttached = true)
    assertTrue(l.run("prepare_new_investment", a).contains("2 payouts"))
    val d = draftOf(l.drafts.single().toJson())
    saveDraft(db, d)
    saveDraft(db, d)
    val inv = getInvestment(db, d.id)!!
    val entries = listInvestmentEntries(db, d.id)
    assertEquals(6, entries.size)
    val h = holdingOf(inv, entries, now)
    assertEquals("payouts don't lower what was put in", listOf(1220250.0, 366733.22), listOf(h.invested, h.income))
    val s = parseDetails(inv).schedule!!
    assertEquals("07/10/2037", toInputDate(s.last))
    assertEquals(15 to 11, totalPayments(s, inv.startDate!!) to dueDates(s, now, inv.maturityDate!!).size)
    assertFalse("no return from premiums alone", hasKnownValue(inv.type, entries))
    undoDraft(db, d)
    assertTrue(listInvestmentEntries(db, d.id).isEmpty())
  }

  @Test fun aStatementIsHandedOver() = withDb { db ->
    var n = 0
    val call = JSONObject().put("role", "assistant").put("tool_calls", JSONArray().put(JSONObject().put("id", "1").put("function", JSONObject().put("name", "open_statement").put("arguments", "{}"))))
    val t = talk(JSONArray(), toolSpecs(false, true), Lookups(db, false, false, now, files = true), {}) { if (n++ == 0) call else JSONObject().put("content", "") }
    assertTrue(t.statement && t.drafts.isEmpty() && t.text.contains("statement"))
    assertFalse(toolSpecs(false).toString().contains("open_statement"))
  }
}
