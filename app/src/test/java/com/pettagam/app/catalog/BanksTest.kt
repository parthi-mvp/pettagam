package com.pettagam.app.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BanksTest {
  @Test fun matchBankNamesShortFormsAndAliases() {
    assertEquals("hdfc", matchBank("HDFC Millennia")?.id)
    assertEquals("sbi", matchBank("State Bank savings")?.id)
    assertEquals("kvb", matchBank("KVB")?.id)
    assertEquals("axis", matchBank("Citibank card")?.id)
    assertEquals("sbicard", matchBank("SBI Card")?.id) // longer match beats "SBI"
    assertEquals("iob", matchBank("Indian Overseas Bank")?.id) // not "Indian Bank"
    assertNull(matchBank("My chit")?.id)
  }

  @Test fun bankFromSenderDltHeadersWithPrefixesAndSuffixes() {
    assertEquals("hdfc", bankFromSender("AD-HDFCBK")?.id)
    assertEquals("icici", bankFromSender("VM-ICICIT-S")?.id)
    assertEquals("kotak", bankFromSender("JD-KOTAKB-T")?.id)
    assertEquals("hdfc", bankFromSender("HDFCBK")?.id)
    assertNull(bankFromSender("+919876543210"))
    assertNull(bankFromSender("AD-SWIGGY"))
  }

  @Test fun networkFromTextCardAlertsThatNameTheNetwork() {
    assertEquals("visa", networkFromText("Rs.1,999 spent on ICICI Bank VISA Card XX8013 at AMAZON"))
    assertEquals("rupay", networkFromText("Your RuPay Credit Card XX1234 was used for UPI"))
    assertEquals("mastercard", networkFromText("Txn on MasterCard ending 5267"))
    assertEquals("amex", networkFromText("American Express Card ending 1005 charged"))
    assertNull(networkFromText("Rs.500 debited from A/c XX9642"))
  }
}
