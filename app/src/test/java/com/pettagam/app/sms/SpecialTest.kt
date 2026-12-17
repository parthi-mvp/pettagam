package com.pettagam.app.sms

import com.pettagam.app.db.Account
import com.pettagam.app.db.Db
import com.pettagam.app.db.Transaction
import com.pettagam.app.db.accountBalances
import com.pettagam.app.db.dbl
import com.pettagam.app.db.migrate
import com.pettagam.app.db.save
import com.pettagam.app.db.str
import com.pettagam.app.lib.localTime
import com.pettagam.app.lib.toInputDate
import com.pettagam.app.db.long
import com.pettagam.app.statement.Statement
import com.pettagam.app.statement.StatementLine
import com.pettagam.app.statement.review
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Invented alerts, in HDFC's and ICICI's wording. */
class SpecialTest {
  private fun at(d: Int, h: Int, m: Int = 0) = localTime(2026, 11, d, h, m)
  private val now = at(17, 12)
  private val toCred = RawSms("1", "AD-HDFCBK", "Sent Rs.1970.00\nFrom HDFC Bank A/C *1234\nTo CRED Club\nOn 03/12/26\nRef 670300000001", at(3, 20))
  private val bill = RawSms("2", "AD-ICICIT", "Payment of Rs 2,000.00 has been received on your ICICI Bank Credit Card XX9012 through Bharat Bill Payment System on 03-DEC-26.", at(4, 6))
  private val billAgain = RawSms("3", "AD-ICICIT", "Payment of Rs 2,000.00 was credited to your card XX9012 on 04-DEC-26.", at(4, 9))
  private val spent = RawSms("4", "AD-HDFCBK", "Amount Spent: Rs.23.6 with HDFC Bank Credit Card 5678 at RAZ*ACME on 2026-12-07:02:52:31 Not You?", at(7, 2, 52))
  private val success = RawSms("5", "AD-HDFCBK", "AutoPay (E-mandate) Success!\nFor Acme Commerce\nTxn Amt:INR23.60\nDt:07/12/2026\nVia:HDFC Bank CC 5678\nMandate ID: X1", at(7, 2, 53))
  private val late = RawSms("6", "AD-HDFCBK", "Rs.471.43 spent on HDFC Bank Card x5678 at GPU SHOP on 2026-11-14:22:33:41.Not U?", at(12, 3))
  private val notice = RawSms("7", "JD-HDFCBK", "AutoPay Alert! Your HDFC Bank Credit Card 4455 bill Total Amt: Rs.1200 will be deducted from your A/C 1234 on 10/DEC/2026. Ignore if paid", at(8, 14))

  private fun withAccounts(block: suspend (Db) -> Unit) = runBlocking {
    val db = Db.open(":memory:")
    migrate(db)
    save(db, Account(id = "bank", name = "bank", type = "bank", institution = "HDFC Bank", last4 = "1234", openingBalance = 10000.0))
    save(db, Account(id = "icici", name = "icici", type = "credit_card", institution = "ICICI Bank", last4 = "9012", openingBalance = 2000.0))
    save(db, Account(id = "hdfc", name = "hdfc", type = "credit_card", institution = "HDFC Bank", last4 = "5678"))
    block(db)
  }
  private suspend fun bring(db: Db, vararg m: RawSms, now: Long = this.now) = importCandidates(db, buildCandidates(db, m.toList(), ai = false, now = now))
  private suspend fun amounts(db: Db) = db.all("SELECT type, amount FROM transactions WHERE deleted = 0 ORDER BY amount").map { it.str("type") to it.dbl("amount") }

  @Test fun aBillPaidForLessThroughCredIsOnePayment() {
    // Together, the debit first, the card's alert first: always what left the bank, and the bill paid in full.
    for (order in listOf(listOf(listOf(bill, toCred)), listOf(listOf(toCred), listOf(bill)), listOf(listOf(bill), listOf(toCred)))) withAccounts { db ->
      for (batch in order) bring(db, *batch.toTypedArray())
      assertEquals(listOf("income" to 30.0, "transfer" to 1970.0), amounts(db))
      assertEquals(mapOf("bank" to 8030.0, "icici" to 0.0, "hdfc" to 0.0), accountBalances(db))
      assertEquals("nothing new in a second scan, nor from the card's other alert", 0, bring(db, toCred, bill, billAgain))
      // The card's statement has it as one line.
      val s = Statement(true, "9012", listOf(StatementLine(at(3, 12), "BBPS PAYMENT", 2000.0, true)), 0.0, at(1, 0), at(6, 0), null)
      review(db, s, "icici")!!.let { assertEquals(Triple(1, 0, 0), Triple(it.matched, it.missing.size, it.extra.size)) }
    }
  }

  @Test fun deductedIsADebit() {
    val p = parseSms(RawSms("1", "AD-HDFCBK", "Amt Deducted! Rs.11000 from your HDFC Bank A/c XX1234 for NEFT txn via HDFC Bank Online Banking", now))!!
    assertEquals(listOf("expense", 11000.0, "1234", "transfer"), listOf(p.type, p.amount, p.last4, p.via))
  }

  @Test fun onlyASmallDifferenceAndOnlyCred() {
    assertEquals(listOf(true, false, false, false), listOf(isCredDiscount("CRED Club", 1970.0, 2000.0), isCredDiscount("CRED Club", 1500.0, 2000.0), isCredDiscount("CREDITFAIR", 1970.0, 2000.0), isCredDiscount("CRED Club", 2000.0, 1970.0)))
    withAccounts { db ->
      bring(db, bill, toCred.copy(body = toCred.body.replace("CRED Club", "TEA SHOP")))
      assertEquals(listOf("expense" to 1970.0, "transfer" to 2000.0), amounts(db))
    }
  }

  @Test fun anAutoPayAndItsSuccessAlertAreOnePayment() {
    for (order in listOf(listOf(listOf(success, spent)), listOf(listOf(spent), listOf(success)), listOf(listOf(success), listOf(spent)))) withAccounts { db ->
      for (batch in order) bring(db, *batch.toTypedArray())
      assertEquals(listOf("expense" to 23.6), amounts(db))
      assertEquals(0, bring(db, success, spent))
    }
    withAccounts { db ->
      buildCandidates(db, listOf(success, spent), ai = false).single().let { assertEquals("RAZ*ACME", it.merchant) } // the one with the shop
      assertEquals("on its own it still counts", 1, bring(db, success))
      assertEquals("another one, the next day, is another", 1, bring(db, success.copy(body = success.body.replace("07/12", "08/12"), date = at(8, 3))))
    }
    withAccounts { db -> // two real ones, one success alert
      assertEquals(2, bring(db, spent, spent.copy(body = spent.body.replace("02:52:31", "02:58:00"), date = at(7, 2, 58)), success))
    }
  }

  @Test fun aLateAlertGoesOnTheDayItWasPaid() {
    withAccounts { db ->
      bring(db, late)
      assertEquals("14/11/2026", toInputDate(db.first("SELECT date FROM transactions")!!.long("date")))
      assertEquals(0, bring(db, late))
    }
    withAccounts { db -> // the statement brought it in already
      save(db, Transaction(accountId = "hdfc", type = "expense", amount = 471.43, date = localTime(2026, 10, 14, 12), source = "statement"))
      assertEquals(0, bring(db, late))
    }
    assertEquals(spent, dated(spent))
  }

  @Test fun anAnnouncedBillIsAddedOnceItsDayIsOver() {
    withAccounts { db ->
      assertEquals(0, bring(db, notice, now = at(10, 23)))
      val c = buildCandidates(db, listOf(notice), ai = false, now = at(11, 0)).single()
      assertEquals(listOf(true, 1200.0, "bank", "10/12/2026"), listOf(c.announced, c.amount, c.accountId, toInputDate(c.sms.date)))
      assertEquals(1, importCandidates(db, listOf(c)))
      assertEquals(0, bring(db, notice))
      assertEquals(8800.0, accountBalances(db)["bank"]!!, 0.001)
      // The debit's own alert, if it comes after all.
      assertEquals(0, bring(db, RawSms("8", "AD-HDFCBK", "Rs.1200.00 debited from HDFC Bank A/c XX1234 on 10-12-26 towards CC AUTOPAY", at(10, 18))))
    }
    withAccounts { db -> // already paid by hand
      save(db, Transaction(accountId = "bank", type = "expense", amount = 1200.0, date = at(9, 9), source = "manual"))
      assertEquals(0, bring(db, notice))
    }
    withAccounts { db -> // the card is here: a transfer, and its "received" alert adds nothing
      save(db, Account(id = "own", name = "own", type = "credit_card", institution = "HDFC Bank", last4 = "4455", openingBalance = 1200.0))
      bring(db, notice)
      assertEquals(listOf("transfer" to 1200.0), amounts(db))
      assertEquals(0.0, accountBalances(db)["own"]!!, 0.001)
      assertEquals(0, bring(db, RawSms("9", "AD-HDFCBK", "PAYMENT OF Rs. 1200.00 RECEIVED TOWARDS YOUR CREDIT CARD ENDING WITH 4455 ON 10-12-2026.", at(10, 20))))
    }
    assertNotNull(autopayNotice(notice.body))
    assertNull(autopayNotice("Rs.1200 will be debited for your SIP on 10/12/2026 from A/C 1234"))
  }

  private fun debit(id: String, text: String, d: Int, h: Int = 10) = RawSms(id, "AD-HDFCBK", text, at(d, h))
  private fun paid(id: String, card: String, d: Int) = RawSms(id, "AD-BANK", "Payment of Rs 5,000.00 has been received towards your credit card ending $card.", at(d, 12))
  private suspend fun all(db: Db) = db.all("SELECT type, account_id, to_account_id FROM transactions WHERE deleted = 0 ORDER BY type, to_account_id, account_id").map { listOf(it.str("type"), it.str("account_id"), it.str("to_account_id")) }

  @Test fun theSameAmountToTwoCardsIsTwoBills() {
    val alerts = listOf(
      debit("a", "Rs.5000.00 debited from A/c XX1234 towards Credit Card XX9012. Ref 633000000001", 3), paid("b", "9012", 3),
      debit("c", "Rs.5000.00 debited from A/c XX1234 towards Credit Card XX5678. Ref 633000000002", 4), paid("d", "5678", 4),
    )
    val both = listOf(listOf("transfer", "bank", "hdfc"), listOf("transfer", "bank", "icici"))
    for (batches in listOf(listOf(alerts), alerts.map { listOf(it) }, alerts.reversed().map { listOf(it) })) withAccounts { db ->
      for (b in batches) bring(db, *b.toTypedArray())
      assertEquals(both, all(db))
      assertEquals("nothing new in a second scan", 0, bring(db, *alerts.toTypedArray()))
    }
  }

  @Test fun theBankThatPaidABillIsTheOneThatSaysSo() {
    val sbi = debit("s", "Rs.5000.00 debited from A/c XX7777 on 03-12-26 for BILLDESK. Ref 633000000003", 3)
    for (batches in listOf(listOf(listOf(sbi, paid("b", "9012", 3))), listOf(listOf(paid("b", "9012", 3)), listOf(sbi)), listOf(listOf(sbi), listOf(paid("b", "9012", 3))))) withAccounts { db ->
      save(db, Account(id = "sbi", name = "sbi", type = "bank", institution = "State Bank of India", last4 = "7777"))
      for (b in batches) bring(db, *b.toTypedArray())
      assertEquals(listOf(listOf("transfer", "sbi", "icici")), all(db))
      assertEquals(0, bring(db, sbi, paid("b", "9012", 3)))
    }
  }

  @Test fun rentOfTheSameAmountAsABillStays() {
    val bill = debit("a", "Rs.5000.00 debited from A/c XX1234 towards Credit Card XX9012. Ref 633000000001", 3)
    val rent = debit("r", "Sent Rs.5000.00 From HDFC Bank A/C *1234 To LANDLORD On 04/12/26 Ref 633000000009", 4)
    for (batches in listOf(listOf(listOf(rent, bill, paid("b", "9012", 3))), listOf(listOf(bill, paid("b", "9012", 3)), listOf(rent)), listOf(listOf(bill), listOf(paid("b", "9012", 3)), listOf(rent)))) withAccounts { db ->
      for (b in batches) bring(db, *b.toTypedArray())
      assertEquals(listOf(listOf("expense", "bank", null), listOf("transfer", "bank", "icici")), all(db))
    }
    withAccounts { db -> // only the card has spoken: the rent is shown as the bill, to confirm or to turn off
      bring(db, paid("b", "9012", 3))
      val c = buildCandidates(db, listOf(rent), ai = false, now = now).single()
      assertEquals("icici", c.paysCardId)
      importCandidates(db, listOf(c.copy(paysCardId = null)))
      assertEquals(listOf("expense", "transfer"), all(db).map { it[0] })
    }
  }

  @Test fun aStatementLinePostedLaterIsTheSamePayment() {
    val sms = debit("p", "INR 640.00 spent on HDFC Bank Card XX5678 at CAFE on 03-12-26", 3)
    suspend fun line(db: Db, d: Int) = save(db, Transaction(accountId = "hdfc", type = "expense", amount = 640.0, date = at(d, 12), source = "statement"))
    withAccounts { db -> line(db, 5); assertEquals(0, bring(db, sms)) }
    withAccounts { db -> line(db, 1); assertEquals("posted before it was paid: another one", 1, bring(db, sms)) }
    withAccounts { db -> line(db, 9); assertEquals("too late", 1, bring(db, sms)) }
  }
}
