package com.pettagam.app.mail

import com.pettagam.app.catalog.bankFromMail
import com.pettagam.app.db.Account
import com.pettagam.app.db.Db
import com.pettagam.app.db.Transaction
import com.pettagam.app.db.dbl
import com.pettagam.app.db.migrate
import com.pettagam.app.db.save
import com.pettagam.app.db.softDelete
import com.pettagam.app.db.str
import com.pettagam.app.sms.MAIL_ID
import com.pettagam.app.sms.ParsedSms
import com.pettagam.app.sms.RawSms
import com.pettagam.app.sms.buildCandidates
import com.pettagam.app.sms.importCandidates
import com.pettagam.app.sms.parseSms
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

/** Made-up emails in the banks' wording as I know it; real ones will add to these. */
class MailTest {
  private val footer = "\nDo not share your OTP with anyone. Exciting offers await, apply now! Your bill is due on 5th. T&C apply."

  private fun read(subject: String, text: String): ParsedSms? = paymentText(subject, text + footer)?.let { parseSms(RawSms("${MAIL_ID}1", "alerts@hdfcbank.net", it, 0)) }
  private fun check(p: ParsedSms?, type: String, amount: Double, last4: String?, merchant: String?) {
    assertNotNull(p)
    assertEquals(listOf(type, amount, last4, merchant), listOf(p!!.type, p.amount, p.last4, p.merchant))
  }

  @Test fun readsTheWaysBanksWordIt() {
    check(read("❗ You have done a UPI txn. Check details!", "Dear Customer,\nRs.120.00 has been debited from account 1234 to VPA swiggy@ybl SWIGGY LTD on 15-12-26. Your UPI transaction reference number is 634912345678."), "expense", 120.0, "1234", "SWIGGY LTD")
    check(read("Rs.523.00 debited via Credit Card **5678", "Dear Customer, Rs.523.00 is debited from your HDFC Bank Credit Card ending 5678 towards AMAZON on 14 Dec, 2026 at 20:11:05."), "expense", 523.0, "5678", "AMAZON")
    check(read("Alert", "Thank you for using your HDFC Bank Credit Card ending 5678 for Rs 99.00 at NETFLIX on 14-12-2026 20:11:05."), "expense", 99.0, "5678", "NETFLIX")
    check(read("Transaction alert for your ICICI Bank Credit Card", "Your ICICI Bank Credit Card XX9012 has been used for a transaction of INR 1,500.00 on Dec 14, 2026 at 08:11:05. Info: BIGBASKET.\nThe Available Credit Limit on your card is INR 98,500.00."), "expense", 1500.0, "9012", "BIGBASKET")
    check(read("Transaction Alert", "This is to inform you that, Rs.250.00 spent on your SBI Credit Card ending 4321 at ZOMATO on 14/12/26."), "expense", 250.0, "4321", "ZOMATO")
    check(read("INR 640 spent on credit card no. XX7788", "Transaction Amount: INR 640\nMerchant Name: UBER INDIA\nAxis Bank Credit Card No. XX7788\nDate & Time: 14-12-2026"), "expense", 640.0, "7788", "UBER INDIA")
    check(read("Alert", "Dear Customer, This is to inform you that Rs.1,999.50 has been debited from your HDFC Bank Credit Card ending 5678 towards ACME INSURANCE on 03 Dec 2026."), "expense", 1999.50, "5678", "ACME INSURANCE")
    check(read("Alert", "We wish to inform you that Rs.10.00 has been debited from your account ending 1234."), "expense", 10.0, "1234", null)
    val c = read("View: Account update for your HDFC Bank A/c", "Rs. 50000.00 is successfully credited to your account **1234 by VPA ravi@okaxis RAVI K on 01-12-26.")!!
    assertEquals(listOf("income", 50000.0, "1234"), listOf(c.type, c.amount, c.last4))
  }

  @Test fun leavesOtherMailAlone() {
    assertNull(read("Your Credit Card Statement - December 2026", "Total amount due Rs 12,000. Rs 500 paid."))
    assertNull(read("OTP for your transaction", "Rs 500 will be debited."))
    assertNull(read("Pre-approved loan offer", "Get Rs 5,00,000 credited today!"))
    assertNull(read("Payment reminder", "Your payment of Rs 4,000 is due on 5 Dec."))
    assertNull(read("Transaction declined", "Your transaction of Rs 400 at AMAZON was declined."))
  }

  @Test fun settingUpAutoPayIsNotAPayment() {
    val setUp = "Your payment for Acme is registered for\nE-mandate (Auto payment) using your HDFC Bank Credit Card ending 5678.\nE-mandate Details:\nCurrent transaction amount\nINR 1999.50\nMaximum transaction amount INR 2500.00\nFrequency: monthly\nTo manage your E-mandates, please visit: https://merchantmandate.hdfc.bank.in"
    assertNull(read("E-mandate", setUp))
    assertNull(read("Alert", setUp))
    assertFalse("nor one that couldn't be read", looksLikePayment(Mail("1", "alerts@hdfcbank.net", "Alert", 0, setUp)))
    assertNull(parseSms(RawSms("1", "AD-HDFCBK", "AutoPay Alert! Your HDFC Bank Credit Card 4455 bill Total Amt: Rs.1200 will be deducted from your A/C 1234 on 10/DEC/2026", 0)))
    // The payment auto-pay then makes still counts.
    check(read("Alert", "Rs.1999.50 has been debited from your HDFC Bank Credit Card ending 5678 towards ACME on 03 Jan, 2027 via E-mandate."), "expense", 1999.50, "5678", "ACME")
  }

  @Test fun onlyTheBanksOwnAddressCounts() {
    assertEquals("hdfc", bankFromMail("alerts@hdfcbank.net")?.id)
    assertEquals("hdfc", bankFromMail("alerts@mail.hdfcbank.bank.in")?.id)
    assertEquals("icici", bankFromMail("credit_cards@icici.bank.in")?.id)
    assertEquals("sbicard", bankFromMail("onlinesbicard@sbicard.com")?.id)
    for (fake in listOf("alerts@hdfcbank.net.evil.com", "alerts@myhdfcbank.net", "hdfcbank.net@gmail.com", "orders@amazon.in")) assertNull(fake, bankFromMail(fake))
  }

  private fun b64(s: String) = Base64.getUrlEncoder().withoutPadding().encodeToString(s.toByteArray())
  private fun message(auth: String, vararg parts: Pair<String, String>) = JSONObject().put("id", "m1").put("internalDate", "1765700000000").put(
    "payload", JSONObject().put("mimeType", "multipart/alternative")
      .put("headers", JSONArray(listOf("From" to "HDFC Bank InstaAlerts <alerts@hdfcbank.net>", "Subject" to "Alert", "Authentication-Results" to auth).map { JSONObject().put("name", it.first).put("value", it.second) }))
      .put("parts", JSONArray(parts.map { JSONObject().put("mimeType", it.first).put("body", JSONObject().put("data", b64(it.second))) })),
  )

  @Test fun decodesHtmlMailAndRefusesForgedSenders() {
    val html = "<html><style>p{color:red}</style><table><tr><td>Dear Customer,<br>&#8377;120.00 has been <b>debited</b> from account&nbsp;1234 to VPA a@ybl TEA&amp;CO on 15-12-26.</td></tr></table></html>"
    val m = mailOf(message("mx.google.com; dkim=pass; dmarc=pass", "text/plain" to "Open in a browser", "text/html" to html))!!
    assertEquals("alerts@hdfcbank.net", m.from)
    val p = parseSms(RawSms("${MAIL_ID}m1", m.from, paymentText(m.subject, m.text)!!, m.date))
    check(p, "expense", 120.0, "1234", "TEA&CO")
    assertNull(mailOf(message("mx.google.com; dmarc=fail (p=REJECT)", "text/html" to html)))
  }

  // ---- The same payment by SMS and by email is one entry.

  private val t0 = 1_765_700_000_000L
  private val min = 60_000L
  private fun sms(amount: Int, at: Long, ref: String? = null) = RawSms("1", "AD-HDFCBK", "Rs $amount debited from A/c XX1234 to TEA SHOP on 14-12-26.${ref?.let { " Ref $it" } ?: ""}", at)
  private fun mail(id: String, amount: Int, at: Long, ref: String? = null) = RawSms("$MAIL_ID$id", "alerts@hdfcbank.net", "Rs.$amount has been debited from account 1234 to TEA SHOP on 14-12-26.${ref?.let { " Reference $it" } ?: ""}", at)

  private fun withAccount(block: suspend (Db, String) -> Unit) = runBlocking {
    val db = Db.open(":memory:")
    migrate(db)
    block(db, save(db, Account(name = "HDFC", type = "bank", institution = "HDFC Bank", last4 = "1234"), silent = true))
  }
  /** Entries added, and alerts left out because the payment was already there. */
  private suspend fun bring(db: Db, vararg m: RawSms): Pair<Int, Int> {
    val found = buildCandidates(db, m.toList(), ai = false)
    return importCandidates(db, found) to m.size - found.size
  }

  @Test fun emailAfterSmsIsTheSamePayment() = withAccount { db, _ ->
    assertEquals(1 to 0, bring(db, sms(20, t0)))
    assertEquals(0 to 1, bring(db, mail("a", 20, t0 + 3 * min)))
    assertEquals(1 to 0, bring(db, mail("b", 45, t0 + 5 * min))) // too small for an SMS: only the email has it
    assertEquals(listOf("email" to 45.0, "sms" to 20.0), db.all("SELECT source, amount FROM transactions ORDER BY source").map { it.str("source") to it.dbl("amount") })
  }

  @Test fun smsAfterEmailIsTheSamePayment() = withAccount { db, _ ->
    assertEquals(1 to 0, bring(db, mail("a", 900, t0)))
    assertEquals(0 to 1, bring(db, sms(900, t0 + min)))
  }

  @Test fun twoEqualPaymentsStayTwo() = withAccount { db, _ ->
    assertEquals(1 to 0, bring(db, sms(20, t0)))
    assertEquals(1 to 1, bring(db, mail("a", 20, t0 + min), mail("b", 20, t0 + 40 * min)))
    assertEquals(0 to 1, bring(db, mail("b", 20, t0 + 40 * min))) // scanning again adds nothing
  }

  @Test fun referenceNumbersDecide() = withAccount { db, _ ->
    bring(db, sms(20, t0, "634912345678"))
    assertEquals(1 to 0, bring(db, mail("a", 20, t0 + min, "634900000000")))
    assertEquals(0 to 1, bring(db, mail("b", 20, t0 + 2 * min, "634912345678")))
  }

  @Test fun severalEmailsAboutOnePaymentAreOneEntry() = withAccount { db, _ ->
    // The bank's SMS, and two differently worded emails, all quoting 10:11:12.
    val text = RawSms("1", "AD-HDFCBK", "Spent Rs.1999.50 On HDFC Bank Card 1234 At ACME* PRO SUB On 2026-12-04:10:11:12.Not You? Call", t0)
    val a = RawSms("${MAIL_ID}a", "alerts@hdfcbank.net", "Rs. 1999.50 has been debited from your HDFC Bank Credit Card ending 1234 towards ACME* PRO SUB on 04 Dec, 2026 at 10:11:12 .", t0 + min)
    val b = a.copy(id = "${MAIL_ID}b", body = "spent using your HDFC Bank Credit Card ending 1234 for Rs 1999.50 at ACME on 04-12-2026 10:11:12.")
    assertEquals(1 to 0, bring(db, text))
    assertEquals(0 to 2, bring(db, a, b))
  }

  @Test fun twoEmailsWithoutAnSmsAreOneEntryTooEvenInLaterScans() = withAccount { db, _ ->
    val a = mail("a", 60, t0, "634912345678")
    assertEquals(1 to 1, bring(db, a, mail("b", 60, t0 + min, "634912345678")))
    assertEquals(0 to 1, bring(db, mail("c", 60, t0 + 2 * min, "634912345678")))
    assertEquals(1 to 0, bring(db, mail("d", 60, t0 + 3 * min, "634900000001"))) // another payment
  }

  @Test fun aDeletedPaymentIsOfferedBackOnceButNeverPicked() = withAccount { db, _ ->
    // By SMS and by two emails; the person deletes the entry.
    val alerts = listOf(mail("a", 60, t0 + min, "634912345678"), mail("b", 60, t0 + 2 * min, "634912345678"))
    bring(db, alerts[0])
    softDelete(db, "transactions", db.first("SELECT id FROM transactions")!!.str("id")!!)
    assertEquals("the Home check stays quiet", 0, buildCandidates(db, listOf(alerts[0]), ai = false).size)
    val back = buildCandidates(db, alerts, ai = false, withDeleted = true).single()
    assertEquals(true to false, back.deleted to back.selected)
    assertEquals(1, importCandidates(db, listOf(back.copy(selected = true))))
    assertEquals(1, db.all("SELECT id FROM transactions WHERE deleted = 0").size)
    assertEquals("and now it's simply there", 0, buildCandidates(db, alerts, ai = false, withDeleted = true).size)
  }

  @Test fun bothSidesOfAMoveBetweenYourAccountsStay() = withAccount { db, _ ->
    save(db, Account(name = "ICICI", type = "bank", institution = "ICICI Bank", last4 = "9012"), silent = true)
    assertEquals(1 to 0, bring(db, sms(5000, t0, "634912345678")))
    val arrived = RawSms("${MAIL_ID}x", "alerts@icicibank.com", "Rs.5000 has been credited to your account 9012 on 14-12-26. Reference 634912345678", t0 + min)
    assertEquals(1 to 0, bring(db, arrived))
  }

  @Test fun anEntryTypedByHandTheSameDayCounts() = withAccount { db, acc ->
    save(db, Transaction(accountId = acc, type = "expense", amount = 300.0, date = t0 - 10 * min, source = "manual"), silent = true)
    assertEquals(0 to 1, bring(db, mail("a", 300, t0)))
    assertEquals(1 to 0, bring(db, mail("b", 301, t0)))
  }

  @Test fun statementsAndUnreadPaymentsAreToldApart() {
    val m = Mail("1", "alerts@hdfcbank.net", "Alert", 0, "Amount Rs 500 was paid somehow")
    assertTrue(looksLikePayment(m))
    assertFalse(looksLikePayment(m.copy(subject = "Your e-statement")))
  }
}
