package com.pettagam.app.statement

import com.pettagam.app.db.Account
import com.pettagam.app.db.Db
import com.pettagam.app.db.Transaction
import com.pettagam.app.db.accountBalances
import com.pettagam.app.db.listAccounts
import com.pettagam.app.db.migrate
import com.pettagam.app.db.save
import com.pettagam.app.lib.localTime
import com.pettagam.app.lib.parseDate
import com.pettagam.app.lib.toInputDate
import com.pettagam.app.sms.importCandidates
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Invented statements, in HDFC's layouts. */
class StatementTest {
  private val bank = """
    HDFC BANK LIMITED
    Account No : 50100012341234 PRIME
    From : 01/11/2026 To : 30/11/2026 Statement of account
    Date Narration Chq./Ref.No. Value Dt Withdrawal Amt. Deposit Amt. Closing Balance
    02/11/26 UPI-ZOMATO LTD-ZOMATO@HDFCBANK-HDFC00 0000533512345678 02/11/26 420.00 9,580.00
    00001-533512345678-LUNCH
    05/11/26 NEFT CR-ICIC0000104-ACME TECHNOLOGIES-N30926 N309260001234567 05/11/26 50,000.00 59,580.00
    Page No .: 1
    HDFC BANK LIMITED
    07/11/26 ATW-416021XXXXXX4321-S1ACMD01-CHENNAI 0000000000004411 07/11/26 2,000.00 57,580.00
    07/11/26 UPI-TEA STALL-TEA@YBL-YESB0000001-533598765432-UPI 0000533598765432 07/11/26 100.00 57,480.00
    07/11/26 UPI-TEA STALL-TEA@YBL-YESB0000001-533598765433-UPI 0000533598765433 07/11/26 100.00 57,380.00
    STATEMENT SUMMARY :-
    Opening Balance Dr Count Cr Count Debits Credits Closing Bal
    10,000.00 4 1 2,620.00 50,000.00 57,380.00
  """
  private val card = """
    HDFC Bank Credit Cards GSTIN: 33AAACH2702H2Z6
    Card No: 5228 52XX XXXX 9876
    Billing Period 12 Oct, 2026 - 11 Nov, 2026
    TOTAL AMOUNT DUE MINIMUM DUE DUE DATE
    C3,540.00 C200.00 01 Dec, 2026
    PREVIOUS STATEMENT DUES PAYMENTS/CREDITS RECEIVED PURCHASES/DEBIT FINANCE CHARGES TOTAL AMOUNT DUE
    C12,000.00 C12,250.00 C3,672.00 C118.00 C3,540.00
    DATE & TIME TRANSACTION DESCRIPTION REWARDS AMOUNT PI
    15/10/2026| 20:14 SWIGGY BANGALORE + 12 C 672.00 l
    20/10/2026| 00:00 CC PAYMENT 000029312345 (Ref# ST262930083000010203040) + C 12,000.00 l
    25/10/2026| 11:02 AMAZON PAY INDIA C 3,000.00 l
    28/10/2026| 00:00 REFUND MYNTRA + C 250.00 l
    11/11/2026| 00:00 FINANCE CHARGES AND GST C 118.00 l
  """

  @Test fun readsTheBankPdfByItsRunningBalance() {
    val s = readStatement(bank)
    assertNull(s.problem)
    assertEquals(listOf(false, true, false, false, false), s.lines.map { it.credit })
    assertEquals(listOf(420.0, 50000.0, 2000.0, 100.0, 100.0), s.lines.map { it.amount })
    assertEquals("1234", s.last4)
    assertEquals(57380.0, s.closing!!, 0.0)
    assertEquals("01/11/2026" to "01/12/2026", toInputDate(s.start) to toInputDate(s.end))
    assertTrue(s.lines[0].text.endsWith("LUNCH"))
    assertEquals("ZOMATO LTD", payee(s.lines[0].text))
    assertEquals("ACME TECHNOLOGIES", payee(s.lines[1].text))
  }

  @Test fun aLostLineIsNoticed() {
    assertNotNull(readStatement(bank.lines().filter { "ATW-" !in it }.joinToString("\n")).problem)
    assertNotNull(readStatement(card.lines().filter { "AMAZON" !in it }.joinToString("\n")).problem)
  }

  @Test fun readsTheCsvWithCommasInNarrations() {
    val s = readStatement(
      """
      Date ,Narration ,Value Dat,Debit Amount ,Credit Amount ,Chq/Ref Number ,Closing Balance
      02/11/26 ,UPI-RAVI, ANNA STORES-X@YBL ,02/11/26 , 420.00 , 0.00 ,0000533512345678 , 9580.00
      05/11/26 ,SALARY ,05/11/26 , 0.00 , 50000.00 ,N309 , 59580.00
      """,
    )
    assertNull(s.problem)
    assertEquals(listOf(420.0 to false, 50000.0 to true), s.lines.map { it.amount to it.credit })
    assertEquals(59580.0, s.closing!!, 0.0)
  }

  @Test fun readsBothCardLayouts() {
    val s = readStatement(card)
    assertNull(s.problem)
    assertTrue(s.card)
    assertEquals("9876", s.last4)
    assertEquals(listOf(672.0 to false, 12000.0 to true, 3000.0 to false, 250.0 to true, 118.0 to false), s.lines.map { it.amount to it.credit })
    assertEquals("SWIGGY BANGALORE", s.lines[0].text)
    assertEquals("CC PAYMENT", payee(s.lines[1].text))
    assertEquals(3540.0, s.closing!!, 0.0)
    assertEquals("12/10/2026" to "12/11/2026", toInputDate(s.start) to toInputDate(s.end))
    assertEquals(listOf(true, false), listOf(s.lines[1], s.lines[3]).map { isBillPayment(it.text) })

    val old = readStatement(
      """
      HDFC Bank Credit Card Statement
      Statement Date:11/11/2026
      Payment Due Date Total Dues Minimum Amount Due
      01/12/2026 1,340.00 200.00
      Opening Balance Payment/ Credits Purchase/ Debits Finance Charges Total Dues
      1,000.00 1,000.00 1,340.00 0.00 1,340.00
      15/10/2026 20:14:10 SWIGGY BANGALORE 12 340.00
      16/10/2026 FLIPKART 1,000.00
      20/10/2026 NETBANKING TRANSFER (Ref# 0001) 1,000.00 Cr
      """,
    )
    assertNull(old.problem)
    assertEquals(listOf(false, false, true), old.lines.map { it.credit })
  }

  @Test fun refusesOtherFiles() {
    assertThrows(StatementError::class.java) { readStatement("Axis Bank statement") }
    assertThrows(StatementError::class.java) { readStatement("HDFC Bank, nothing here") }
  }

  @Test fun addsOnlyWhatIsMissingThenCorrectsTheStart() = runBlocking {
    val db = Db.open(":memory:")
    migrate(db)
    save(db, Account(id = "b", name = "HDFC", type = "bank", openingBalance = 9000.0)) // really 10,000
    val s = readStatement(bank)
    save(db, Transaction(accountId = "b", type = "expense", amount = 420.0, date = localTime(2026, 10, 2, 13, 5), note = "Sent Rs.420 Ref 533512345678", source = "sms"))
    save(db, Transaction(accountId = "b", type = "expense", amount = 100.0, date = localTime(2026, 10, 7, 9), source = "manual")) // one of two teas
    save(db, Transaction(accountId = "b", type = "expense", amount = 77.0, date = localTime(2026, 10, 9), source = "manual"))
    save(db, Transaction(accountId = "b", type = "expense", amount = 5.0, date = localTime(2026, 11, 3), source = "manual")) // after the statement

    var r = review(db, s, "b")!!
    assertEquals(2, r.matched)
    assertEquals(listOf(50000.0, 2000.0, 100.0), r.missing.map { it.candidate.amount })
    assertEquals(listOf(77.0), r.extra.map { it.amount })
    assertEquals(3, importCandidates(db, r.missing.map { it.candidate }))

    r = review(db, s, "b")!!
    assertEquals(5 to 0, r.matched to r.missing.size)
    assertEquals(1077.0, s.closing!! - r.balance!!, 0.001)
    correctOpening(db, r.account, s.closing!! - r.balance!!)
    assertEquals(s.closing!!, accountBalances(db, s.end)["b"]!!, 0.001)
    assertEquals(s.closing!! - 5, accountBalances(db)["b"]!!, 0.001)
    assertEquals(2000.0, accountBalances(db)[listAccounts(db).first { it.type == "cash" }.id]!!, 0.001)
  }

  /** Adds the account a statement describes, then its lines: that must lead to the statement's closing figure. */
  private fun addedFrom(s: Statement) = runBlocking {
    val f = newAccountParams(s).toMap()
    val db = Db.open(":memory:")
    migrate(db)
    save(db, Account(id = "n", name = f["name"]!!, type = f["type"]!!, institution = f["institution"], last4 = f["last4"], openingBalance = f["opening"]!!.toDouble(), openingDate = parseDate(f["since"]!!)))
    importCandidates(db, review(db, s, "n")!!.missing.map { it.candidate })
    val r = review(db, s, "n")!!
    assertEquals(0, r.missing.size)
    assertTrue(settled(s.closing!! - r.balance!!, s.card))
    f
  }

  @Test fun aNewAccountIsFilledInFromItsStatement() {
    val b = addedFrom(readStatement(bank))
    assertEquals(listOf("bank", "HDFC Bank", "HDFC Bank", "1234", "10000", "01/11/2026", null), listOf("type", "name", "institution", "last4", "opening", "since", "limit").map { b[it] })
    val limits = "TOTAL CREDIT LIMIT AVAILABLE CREDIT LIMIT AVAILABLE CASH LIMIT\nC3,00,000 C2,96,460 C1,20,000\n"
    val c = addedFrom(readStatement(card.replace("    DATE & TIME", limits + "    DATE & TIME").replace("Credit Cards", "RuPay Credit Cards")))
    assertEquals(listOf("credit_card", "HDFC Bank card", "9876", "12000", "12/10/2026", "300000", "11", "1", "rupay"), listOf("type", "name", "last4", "opening", "since", "limit", "billingDay", "dueDay", "network").map { c[it] })
    // A swipe from before the billing period is on this bill too.
    assertEquals("10/10/2026", addedFrom(readStatement(card.replace("15/10/2026| 20:14", "10/10/2026| 20:14")))["since"])
    // Nothing printed: worked back from the closing figure, and the rest stays empty.
    val bare = readStatement(card).copy(opening = null)
    assertEquals(listOf("12000", null, "1"), newAccountParams(bare).toMap().let { listOf(it["opening"], it["limit"], it["dueDay"]) })
  }

  @Test fun knowsWhoseStatementItIs() {
    assertEquals("icici", issuer(listOf("ICICI Bank Credit Card", "02/11/2026 AXIS BANK EMI 420.00"))?.id)
    assertEquals("axis", issuer(listOf("Statement", "02/11/2026 HDFC BANK LOAN 420.00", "Write to help@axisbank.com"))?.id)
    assertEquals("sbi", issuer(listOf("Summary", "02/11/2026 ZOMATO 1.00", "www.sbi.bank.in"))?.id)
    assertNull(issuer(listOf("Summary", "02/11/2026 HDFC BANK LOAN 420.00")))
    val s = readStatement(bank)
    val hdfc = Account(id = "h", name = "h", type = "bank", institution = "HDFC Bank")
    assertEquals("h", accountFor(s, listOf(hdfc))?.id) // no digits to tell it apart
    assertNull(accountFor(s, listOf(hdfc.copy(last4 = "9999"))))
    assertNull(accountFor(s.copy(bank = "Axis Bank"), listOf(hdfc)))
  }

  @Test fun aStatementAroundTheOpeningDate() = runBlocking {
    val db = Db.open(":memory:")
    migrate(db)
    val s = readStatement(bank)
    val b = Account(id = "b", name = "HDFC", type = "bank", openingBalance = s.closing!!, openingDate = s.end)
    save(db, b)
    var r = review(db, s, "b")!! // starts right where the statement ends: its closing balance is the start
    assertEquals(s.closing!!, r.balance!!, 0.001)
    assertEquals(0.0, r.missing.sumOf { effect(r.account, it) }, 0.0)
    save(db, b.copy(openingDate = s.end + 1)) // later: nothing to compare with
    assertNull(review(db, s, "b")!!.balance)
    save(db, b.copy(openingBalance = 10000.0, openingDate = s.start))
    r = review(db, s, "b")!!
    assertEquals(s.closing!!, r.balance!! + r.missing.sumOf { effect(r.account, it) }, 0.001)
  }

  @Test fun aCardBillBecomesATransferAndTheCardOwesItsTotalDue() = runBlocking {
    val db = Db.open(":memory:")
    migrate(db)
    save(db, Account(id = "b", name = "HDFC", type = "bank", institution = "HDFC Bank", openingBalance = 20000.0))
    save(db, Account(id = "c", name = "Card", type = "credit_card", institution = "HDFC Bank", openingBalance = 12000.0))
    save(db, Transaction(accountId = "b", type = "expense", amount = 12000.0, date = localTime(2026, 9, 19, 10), merchant = "CRED"))
    val s = readStatement(card)
    importCandidates(db, review(db, s, "c")!!.missing.map { it.candidate })
    val r = review(db, s, "c")!!
    assertEquals(5 to 0, r.matched to r.missing.size)
    assertEquals(3540.0, r.balance!!, 0.001)
    assertEquals(8000.0, accountBalances(db)["b"]!!, 0.001) // paid once
  }
}
