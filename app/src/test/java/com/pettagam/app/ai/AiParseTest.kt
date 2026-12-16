package com.pettagam.app.ai

import com.pettagam.app.sms.looksLikeTxn
import com.pettagam.app.sms.redactSms
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AiParseTest {
  private val cats = listOf(Cat("Food & Dining", "expense"), Cat("Salary", "income"))
  private fun item(vararg p: Pair<String, Any>) = JSONObject(p.toMap())

  @Test fun readAiSmsKeepsValidItemsAndDropsJunk() {
    val reply = "```json\n" + JSONObject().put(
      "items",
      JSONArray(
        listOf(
          item("i" to 0, "type" to "expense", "amount" to "1,250.50", "merchant" to " Swiggy ", "category" to "food & dining"),
          item("i" to 1, "type" to "income", "amount" to 50000, "merchant" to "", "category" to "Food & Dining"), // wrong-kind category → null
          item("i" to 1, "type" to "expense", "amount" to 5), // duplicate index
          item("i" to 9, "type" to "expense", "amount" to 5), // out of range
          item("i" to 2, "type" to "refund", "amount" to 5),
          item("i" to 2, "type" to "expense", "amount" to -5),
        ),
      ),
    ).toString() + "\n```"
    assertEquals(
      listOf(AiSmsItem(0, "expense", 1250.5, "Swiggy", "Food & Dining"), AiSmsItem(1, "income", 50000.0, null, null)),
      readAiSms(reply, 3, cats),
    )
    assertEquals(emptyList<AiSmsItem>(), readAiSms("{\"nope\":1}", 3, cats))
    assertThrows(Exception::class.java) { readAiSms("not json", 3, cats) }
  }

  @Test fun matchNameOnlyReturnsNamesFromTheList() {
    assertEquals("Salary", matchName("SALARY", listOf("Salary")))
    assertNull(matchName("Bonus", listOf("Salary")))
    assertNull(matchName(42, listOf("Salary")))
  }

  @Test fun redactSmsMasksAccountDigitsAndLongRefsButKeepsAmounts() {
    assertEquals("Rs 150000.00 debited from A/c XX#### Ref #########", redactSms("Rs 150000.00 debited from A/c XX1234 Ref 412345678901"))
  }

  @Test fun redactSmsHidesNamesUpiIdsPlainAccountDigitsAndBalances() {
    assertEquals(
      "Dear customer, Rs.450 debited from a/c no. XX#### to ****@okicici. Avl Bal Rs ####",
      redactSms("Dear Parthiban, Rs.450 debited from a/c no. 1234 to ravi.k@okicici. Avl Bal Rs 10,234.50"),
    )
    assertEquals("INR 2,000.00 spent on HDFC Bank Card ending XX#### at AMAZON", redactSms("INR 2,000.00 spent on HDFC Bank Card ending 5678 at AMAZON"))
    assertEquals("Dear customer: Rs 99 paid", redactSms("Hi Ravi Kumar: Rs 99 paid"))
  }

  @Test fun looksLikeTxnSkipsOtpsAndAmountLessTexts() {
    assertTrue(looksLikeTxn("INR 500 moved to your wallet by Paytm"))
    assertFalse(looksLikeTxn("Your OTP for Rs 500 payment is 123456"))
    assertFalse(looksLikeTxn("Hello, your statement is ready"))
  }

  @Test fun readAiDraftMapsNamesAndValidatesFields() {
    val reply = JSONObject(mapOf("type" to "expense", "amount" to "450", "account" to "hdfc savings", "category" to "Food & Dining", "merchant" to "Swiggy", "date" to "2026-11-03")).toString()
    assertEquals(
      AiDraft(type = "expense", amount = 450.0, account = "HDFC Savings", toAccount = null, category = "Food & Dining", merchant = "Swiggy", note = null, date = "03/11/2026"),
      readAiDraft(reply, listOf("HDFC Savings", "Cash"), cats),
    )
    val bad = readAiDraft(JSONObject(mapOf("type" to "gift", "amount" to -1, "account" to "SBI", "date" to "3 Nov")).toString(), listOf("Cash"), cats)
    assertEquals("expense", bad.type)
    assertNull(bad.amount)
    assertNull(bad.account)
    assertNull(bad.date)
  }

  @Test fun readAiPicksKeepsInRangeNonEmptyValuesOnce() {
    val picks = readAiPicks(
      JSONObject().put("items", JSONArray(listOf(item("i" to 0, "value" to " Swiggy "), item("i" to 0, "value" to "X"), item("i" to 5, "value" to "Y"), item("i" to 1, "value" to "")))).toString(),
      2,
    )
    assertEquals(listOf(0 to "Swiggy"), picks.toList())
  }

  @Test fun readAiSuggestionKeepsOnlyNamesFromTheLists() {
    val r = readAiSuggestion(
      JSONObject().put("category", "subscriptions").put("tags", JSONArray(listOf("business", "Made Up", "Business", "Tax saving", "Shared", "Reimbursable"))).toString(),
      listOf("Subscriptions", "Food & Dining"),
      listOf("Business", "Tax saving", "Shared", "Reimbursable"),
    )
    assertEquals(ReadAiSuggestion("Subscriptions", listOf("Business", "Tax saving", "Shared")), r)
    assertEquals(ReadAiSuggestion(null, emptyList()), readAiSuggestion("{\"category\": null}", listOf("A"), listOf("B")))
    // One new tag is allowed; a category name or an over-long label is not.
    assertEquals(listOf("Work tools"), readAiSuggestion("{\"category\": \"A\", \"tags\": [], \"new_tag\": \" #Work tools \"}", listOf("A"), listOf("B")).tags)
    assertEquals(emptyList<String>(), readAiSuggestion("{\"tags\": [], \"new_tag\": \"a\"}", listOf("A"), listOf("B")).tags)
    assertEquals(listOf("B"), readAiSuggestion("{\"tags\": [\"B\"], \"new_tag\": \"b\"}", listOf("A"), listOf("B")).tags)
  }
}
