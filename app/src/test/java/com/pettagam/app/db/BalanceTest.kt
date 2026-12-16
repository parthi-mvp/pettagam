package com.pettagam.app.db

import org.junit.Assert.assertEquals
import org.junit.Test

class BalanceTest {
  @Test fun balanceOfAssetsAddTheFlowLiabilitiesShowWhatIsOwed() {
    assertEquals(750.0, balanceOf("bank", 1000.0, -250.0), 0.0) // spent 250 from savings
    assertEquals(2500.0, balanceOf("credit_card", 2000.0, -500.0), 0.0) // card spend raises the due
    assertEquals(300.0, balanceOf("pay_later", 0.0, -300.0), 0.0) // Pay Later behaves like a card
    assertEquals(4000.0, balanceOf("borrowed", 5000.0, 1000.0), 0.0) // paying a person back lowers what's owed
    assertEquals(2500.0, balanceOf("lent", 2000.0, 500.0), 0.0) // lending more is an asset that grows
  }
}
