package com.pettagam.app.sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ParserTest {
  private fun sms(body: String) = RawSms(address = "AD-HDFCBK", body = body, date = 1762000000000)

  @Test fun upiDebitWithBalance() {
    val r = parseSms(sms("Rs.450.00 debited from A/c XX1234 on 02-11-26 to VPA swiggy@icici. UPI Ref 123456. Avl Bal Rs 10,234.50 -HDFC Bank"))
    assertNotNull(r); r!!
    assertEquals("expense", r.type)
    assertEquals(450.0, r.amount, 0.0)
    assertEquals("1234", r.last4)
    assertEquals(10234.5, r.balance!!, 0.0)
    assertEquals("swiggy@icici", r.merchant)
    assertEquals("Food & Dining", r.categoryHint)
  }

  @Test fun creditCardSpend() {
    val r = parseSms(sms("INR 1,299.00 spent on ICICI Bank Card XX5678 on 01-Nov-26 at AMAZON PAY. Avl Lmt: INR 85,000.00. To dispute call 1800"))
    assertNotNull(r); r!!
    assertEquals("expense", r.type)
    assertEquals(1299.0, r.amount, 0.0)
    assertEquals("5678", r.last4)
    assertEquals("card", r.instrument)
    assertEquals("AMAZON PAY", r.merchant)
    assertEquals(85000.0, r.balance!!, 0.0)
    assertEquals("Shopping", r.categoryHint)
  }

  @Test fun salaryCredit() {
    val r = parseSms(sms("Your A/c XXXXX4321 is credited with Rs.50,000.00 on 01/11/2026 by NEFT-ACME CORP SALARY. Avl Bal: Rs.1,20,000.00"))
    assertNotNull(r); r!!
    assertEquals("income", r.type)
    assertEquals(50000.0, r.amount, 0.0)
    assertEquals("4321", r.last4)
    assertEquals(120000.0, r.balance!!, 0.0)
    assertEquals("Salary", r.categoryHint)
  }

  @Test fun sbiStyleDebitThenCreditedToBeneficiaryIsAnExpense() {
    val r = parseSms(sms("Dear UPI user A/C X9876 debited by 500.0 on date 02Nov26 trf to RAMESH K Refno 123456789. If not u? call 1800111109. -SBI Rs 500"))
    assertNotNull(r); r!!
    assertEquals("expense", r.type)
    assertEquals("9876", r.last4)
  }

  @Test fun cardBillPaymentReceived() {
    val r = parseSms(sms("Payment of Rs 5,000.00 has been received towards your credit card ending 5678. Thank you."))
    assertNotNull(r); r!!
    assertEquals("income", r.type)
    assertEquals(5000.0, r.amount, 0.0)
    assertEquals("5678", r.last4)
  }

  @Test fun ignoresOtpRemindersPromosAndFailures() {
    assertNull(parseSms(sms("123456 is your OTP for txn of Rs 999 at FLIPKART. Do not share.")))
    assertNull(parseSms(sms("Your card XX5678 bill of Rs 12,000 is due on 05-Nov. Min amt due Rs 600.")))
    assertNull(parseSms(sms("Get a pre-approved personal loan of Rs 5,00,000. Apply now!")))
    assertNull(parseSms(sms("Txn of Rs 200 on card XX5678 at ZOMATO declined due to insufficient limit")))
    assertNull(parseSms(sms("Rs 1,000 will be debited from your A/c XX1234 on 05-Nov towards SIP")))
  }

  @Test fun sameSmsHashesIdentically() {
    val body = "Rs.100 debited from A/c XX1234 to VPA a@b"
    assertEquals(parseSms(sms(body))?.hash, parseSms(sms(body))?.hash)
  }

  @Test fun catalogueRulesSpecificCategoriesWinOverBroadOnes() {
    fun hint(body: String) = parseSms(sms(body))?.categoryHint
    assertEquals("Mobile & Internet", hint("Rs.299.00 debited from A/c XX1234 on 02-11-26 for Jio recharge. UPI Ref 1"))
    assertEquals("Subscriptions", hint("INR 649.00 spent on HDFC Bank Card XX5678 at NETFLIX.COM on 01-Nov-26"))
    assertEquals("Tax Refund", hint("Rs.12,400.00 credited to A/c XX1234 on 02-11-26 towards Income Tax Refund CPC"))
    assertEquals("Refund / Cashback", hint("Rs.499.00 credited to A/c XX1234 on 02-11-26 refund from MYNTRA"))
    assertEquals("Insurance", hint("Rs.25,000.00 debited from A/c XX1234 on 02-11-26 for LIC premium"))
  }

  @Test fun atmWithdrawalsAreFlagged() {
    val atm = parseSms(sms("Rs.5000.00 withdrawn at ATM S1AW000123 from A/c XX1234 on 03-11-26. Avl Bal Rs 20,000.00 -HDFC Bank"))
    assertNotNull(atm); atm!!
    assertEquals("expense", atm.type)
    assertTrue(atm.atm)
    assertEquals("ATM withdrawal", atm.merchant)
    assertNull(atm.categoryHint)
    val nfs = parseSms(sms("A/c X9876 debited by Rs 2,000.00 on 02Nov26 for NFS cash withdrawal. -SBI"))
    assertEquals(true, nfs?.atm)
    val deposit = parseSms(sms("Rs.3000.00 cash deposited at ATM to A/c XX1234 on 03-11-26 -HDFC Bank"))
    assertFalse(deposit?.atm ?: false)
    val spend = parseSms(sms("INR 649.00 spent on HDFC Bank Card XX5678 at NETFLIX.COM on 01-Nov-26"))
    assertEquals(false, spend?.atm)
  }

  @Test fun atmAlertByDebitCardDigitsComeFromTheCard() {
    val r = parseSms(sms("Thanks for using HDFC Bank Debit Card XX5678 for Rs 5000.00 at ATM S1AW000123 on 2026-11-03. Avl Bal Rs 15,000.00"))
    assertNotNull(r); r!!
    assertTrue(r.atm)
    assertEquals("5678", r.last4)
    assertEquals("card", r.instrument)
  }

  @Test fun creditCardBillPaymentsAreRecognisedSpendsAndRefundsAreNot() {
    fun sms(body: String) = parseSms(RawSms(address = "HDFCBK", date = 1, body = body))
    val a = sms("DEAR HDFCBANK CARDMEMBER, PAYMENT OF Rs. 341517.00 RECEIVED TOWARDS YOUR CREDIT CARD ENDING WITH 5267 ON 31-10-2026")
    assertEquals("income", a?.type)
    assertEquals(true, a?.cardPayment)
    assertNull(a?.categoryHint)
    assertEquals(true, sms("HDFC Bank Cardmember, Payment of Rs 341517 was credited to your card ending 5267 on 31/OCT/2026.")?.cardPayment)
    assertEquals(true, sms("HDFC Bank Cardmember, Online Payment of Rs.73820 vide Ref# 2741032131VFJVZ was credited to your card ending 5267")?.cardPayment)
    assertEquals(false, sms("Spent Rs.8440.77 On HDFC Bank Card 5267 At ANTHROPIC* CLAUDE SUB On 2026-11-03")?.cardPayment)
    assertEquals(false, sms("Alert! Rs. 75.97 refunded by ZOMATO GURGAON IND on 30/AUG/2026 & adjusted against HDFC Bank Credit Card 5267")?.cardPayment)
  }

  @Test fun paymentMethodHowTheMoneyMoved() {
    fun via(body: String) = parseSms(RawSms(address = "HDFCBK", date = 1, body = body))?.via
    assertEquals("upi", via("Rs.500 debited from A/c XX9642 on 03-11-26 to VPA kanaga@okaxis (UPI Ref 123456789012)"))
    assertEquals("card", via("Spent Rs.8440.77 On HDFC Bank Card 5267 At ANTHROPIC* CLAUDE SUB On 2026-11-03"))
    assertEquals("atm", via("Rs.2,000.00 withdrawn at ATM from A/c XX9642 on 03-11-26 at MG ROAD"))
    assertEquals("transfer", via("Your A/c XX9642 is credited with INR 65,000.00 on 03-11-26 by NEFT from ACME (SALARY)"))
    assertEquals("transfer", via("Rs 5,000 debited from A/c XX9642 via IMPS to RAVI ref 1234"))
    assertEquals("autopay", via("Rs 1,200 debited from A/c XX9642 towards NACH mandate for HDFC LIFE"))
    assertNull(via("Rs 300 debited from A/c XX9642 on 03-11-26"))
  }

  @Test fun wordsInsideNamesAndOtpWarningsDoNotHideAPayment() {
    assertEquals("ASHWIN", parseSms(sms("Rs 500 debited from A/c XX1234 to ASHWIN on 02-11-26"))?.merchant)
    assertEquals(500.0, parseSms(sms("Rs 500 debited from A/c XX1234 on 02-11-26 to SWIGGY. Never share your OTP with anyone."))!!.amount, 0.0)
    assertNotNull(parseSms(sms("Rs 500 debited from A/c XX1234 on 02-11-26. Do not share OTP/PIN. -HDFC Bank")))
    assertNull(parseSms(sms("Do not share OTP 123456 for txn of Rs 999 at FLIPKART.")))
    assertNull(parseSms(sms("Your OTP is 123456. Txn of Rs 999 at FLIPKART. Do not share OTP.")))
    assertNull(parseSms(sms("Win Rs 5000! Offers on your card. Rs 100 paid back")))
  }

  @Test fun thePopUpKnowsTheSameMessages() {
    assertTrue(SmsPopup.looksLikeBankTxn("Rs 500 debited from A/c XX1234 to ASHWIN.\nNever share your OTP with anyone."))
    assertFalse(SmsPopup.looksLikeBankTxn("123456 is your OTP for txn of Rs 999 at FLIPKART. Do not share."))
  }

  @Test fun theAccountThatPaidAndWhatHappened() {
    val refund = parseSms(sms("Rs 500 refunded to your Debit Card XX5678 by AMAZON on 02-11-26"))!!
    assertEquals("income", refund.type)
    val bill = parseSms(sms("Rs 9,000 debited from A/c XX1234 on 02-11-26 towards Credit Card XX9012"))!!
    assertEquals(listOf("expense", "1234", "account"), listOf(bill.type, bill.last4, bill.instrument))
    assertEquals("5678", parseSms(sms("INR 100 spent on Card XX5678 linked to A/c XX1234 at SHOP"))?.last4)
    assertEquals("9012", parseSms(sms("Payment of Rs 9,000 received from A/c XX1234 towards your Credit Card XX9012"))?.last4)
    assertEquals(false, parseSms(sms("Rs 700 spent using ATM Card XX5678 at BIG BAZAAR on 02-11-26"))?.atm)
    assertEquals(false, parseSms(sms("Rs 700 debited from A/c XX1234 to SWIGGY. Never share your ATM PIN"))?.atm)
    assertEquals(true, parseSms(sms("Rs 700 withdrawn from A/c XX1234 at MG ROAD ATM using ATM Card"))?.atm)
  }
}
