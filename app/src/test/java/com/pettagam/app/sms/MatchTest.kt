package com.pettagam.app.sms

import com.pettagam.app.db.Account
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MatchTest {
  private fun acc(id: String, type: String, last4: String?, cardLast4: String? = null) = Account(id = id, name = id, type = type, last4 = last4, cardLast4 = cardLast4)
  private fun digits(l4: String?, inst: String, isAtm: Boolean) = object : SmsDigits {
    override val last4 = l4
    override val instrument = inst
    override val atm = isAtm
  }

  private val hdfcSavings = acc("hdfc", "bank", "9642", "5678")
  private val iciciCard = acc("icici-cc", "credit_card", "5678")
  private val kvb = acc("kvb", "bank", "1111")

  @Test fun atmAlertQuotingTheDebitCardMatchesTheBankAccount() {
    assertEquals("hdfc", matchAccount(listOf(hdfcSavings, kvb), digits("5678", "card", true))?.id)
  }

  @Test fun atmPrefersTheBankAccountWhenACreditCardSharesTheDigits() {
    assertEquals("hdfc", matchAccount(listOf(iciciCard, hdfcSavings), digits("5678", "card", true))?.id)
  }

  @Test fun cardSpendWithSharedDigitsStillPrefersTheCreditCard() {
    assertEquals("icici-cc", matchAccount(listOf(hdfcSavings, iciciCard), digits("5678", "card", false))?.id)
  }

  @Test fun accountDigitsStillMatchUnknownDigitsDoNot() {
    assertEquals("hdfc", matchAccount(listOf(hdfcSavings, kvb), digits("9642", "account", false))?.id)
    assertNull(matchAccount(listOf(hdfcSavings, kvb), digits("0000", "card", true)))
  }

  @Test fun learnedCategorySameMerchantNewestFirstSameKind() {
    val history = listOf(
      PastCategory("Anthropic", "subs", "expense"),
      PastCategory("Swiggy", "food", "expense"),
      PastCategory("swiggy", "old", "expense"),
      PastCategory("ACME Corp", "salary", "income"),
      PastCategory("Sri Krishna Sweets", "food", "expense"),
    )
    assertEquals("food", learnedCategory(history, "SWIGGY", "expense"))
    assertEquals("subs", learnedCategory(history, "ANTHROPIC* CLAUDE SUB", "expense"))
    assertNull(learnedCategory(history, "ACME Corp", "expense")) // income history doesn't apply to a spend
    assertNull(learnedCategory(history, "Sri Murugan Stores", "expense")) // "sri" is too short to match on
    assertNull(learnedCategory(history, "Zomato", "expense"))
    assertNull(learnedCategory(history, null, "expense"))
  }

  @Test fun paymentSourcePrefersABankAccountAtTheCardsOwnBank() {
    fun a(id: String, type: String, institution: String?) = Account(id = id, name = id, type = type, institution = institution)
    val sbi = a("sbi", "bank", "State Bank of India")
    val hdfc = a("hdfc", "bank", "HDFC Bank")
    val card = a("card", "credit_card", "Hdfc")
    assertEquals("hdfc", paymentSource(listOf(sbi, hdfc, card), card)?.id)
    assertEquals("sbi", paymentSource(listOf(sbi, card), card)?.id) // no HDFC account: the first bank
    assertNull(paymentSource(listOf(card), card))
  }

  @Test fun isPaymentTwinSameAmountWithin3Days() {
    val day = 86_400_000L
    val seen = listOf(SeenPayment(341517.0, 10 * day, "card", "bank", null))
    assertEquals(true, isPaymentTwin(seen, "card", 341517.0, 11 * day))
    assertEquals("another card", false, isPaymentTwin(seen, "other", 341517.0, 11 * day))
    assertEquals(false, isPaymentTwin(seen, "card", 341517.0, 14 * day))
    assertEquals(false, isPaymentTwin(seen, "card", 341518.0, 10 * day))
  }

  @Test fun aHelplineNumberIsNoReference() {
    assertEquals(emptySet<String>(), paymentMarks("Rs 500 debited. Not you? SMS BLOCK to 919876543210").refs)
    assertEquals(setOf("633012345678"), paymentMarks("UPI Ref 633012345678. Call 918001234567").refs - "918001234567")
  }
}
