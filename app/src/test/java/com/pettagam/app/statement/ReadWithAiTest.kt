package com.pettagam.app.statement

import com.pettagam.app.ai.AiHttpException
import com.pettagam.app.ai.Cat
import com.pettagam.app.lib.toInputDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Invented statements; the AI's answers are canned. */
class ReadWithAiTest {
  private val cats = listOf(Cat("Food & Dining", "expense"), Cat("Salary", "income"))
  private val bank = """
    MR RAVI KUMAR Account No : 50100012341234
    12 GANDHI STREET CHENNAI 600001 ravi.kumar@gmail.com
    Statement From : 01/11/2026 To : 30/11/2026
    Date Narration Withdrawal Deposit Balance
    02-11-2026 UPI-ZOMATO LTD-ZOMATO@HDFCBANK-533512345678 420.00 9,580.00
    LUNCH
    MR RAVI KUMAR Account No : 50100012341234
    05-11-2026 NEFT ACME TECH 50,000.00 59,580.00
  """
  private fun answer(rows: String, more: String = "\"kind\":\"account\",\"opening\":10000,\"closing\":59580,\"start\":\"2026-11-01\",\"end\":\"2026-11-30\"") = "{$more,\"rows\":[$rows]}"
  private val zomato = """{"l":4,"d":"2026-11-02","p":"Zomato","a":420,"c":false,"b":9580,"k":"food & dining","t":null}"""
  private val acme = """{"l":7,"d":"2026-11-05","p":"Acme Tech","a":"50,000.00","c":true,"b":59580,"k":"Salary","t":null,"f":"bribe","r":true}"""

  @Test fun masksWhoTheStatementIsForAndKeepsThePayments() {
    val sent = maskLines(bank.trim().lines().map { it.trim() })
    val all = sent.joinToString("\n")
    for (secret in listOf("RAVI", "KUMAR", "GANDHI", "CHENNAI", "600001", "1234", "gmail", "533512345678", "ZOMATO@")) assertFalse("$secret in\n$all", secret in all)
    assertTrue("01/11/2026 To : 30/11/2026" in sent[2])
    assertTrue("ZOMATO LTD" in sent[4] && sent[4].endsWith("420.00 9,580.00"))
    assertEquals("05-11-2026 NEFT ACME TECH 50,000.00 59,580.00", sent[7])
    assertEquals("01/11/2026 TJ MAXX 420.00", maskLines(listOf("01/11/2026 TJ MAXX 420.00"))[0])
  }

  @Test fun readsAnAccountAndProvesItByTheBalance() = runBlocking {
    val s = readWithAi(bank, cats) { answer("$zomato,$acme") }
    assertNull(s.problem)
    assertEquals(listOf("Zomato" to false, "Acme Tech" to true), s.lines.map { it.payee to it.credit })
    assertEquals(listOf("Food & Dining", "Salary"), s.lines.map { it.category })
    assertTrue("533512345678" in s.lines[0].text && s.lines[0].text.endsWith("LUNCH")) // the real reference, for matching
    assertEquals("01/11/2026" to "01/12/2026", toInputDate(s.start) to toInputDate(s.end))
    assertEquals("1234", s.last4)
    assertEquals(null to true, s.lines[1].fee to s.lines[1].auto) // only fees it was told about
  }

  @Test fun aMissedOrInventedLineIsNoticed() = runBlocking {
    assertNotNull(readWithAi(bank, cats) { answer(zomato) }.problem)
    val made = readWithAi(bank, cats) { answer("$zomato,$acme,${acme.replace("50,000.00", "777")}") }
    assertNotNull(made.problem)
    assertEquals(2, made.lines.size)
    // The wrong side is put right by the balance.
    assertEquals(listOf(false, true), readWithAi(bank, cats) { answer("${zomato.replace("false", "true")},$acme") }.lines.map { it.credit })
  }

  @Test fun aCardMustAddUpToItsTotalDue() = runBlocking {
    val card = "Card No: 5228 52XX XXXX 9876\n15/10/2026 SWIGGY 672.00\n20/10/2026 CC PAYMENT 1,000.00 Cr"
    val rows = """{"l":1,"d":"2026-10-15","p":"Swiggy","a":672,"c":false,"b":null,"k":null,"t":null},{"l":2,"d":"2026-10-20","p":null,"a":1000,"c":true,"b":null,"k":null,"t":"bill"}"""
    fun due(n: Int) = "\"kind\":\"card\",\"opening\":1000,\"closing\":$n,\"start\":null,\"end\":null"
    val s = readWithAi(card, cats) { answer(rows, due(672)) }
    assertNull(s.problem)
    assertEquals(listOf("other", "bill"), s.lines.map { it.kind })
    assertEquals("9876", s.last4)
    assertNotNull(readWithAi(card, cats) { answer(rows, due(900)) }.problem)
  }

  @Test fun longStatementsGoInPartsAndOneFailedPartFailsAll() {
    val long = (1..130).joinToString("\n") { "02/11/2026 SHOP $it $it.00" }
    val none = "\"kind\":\"card\",\"opening\":0,\"closing\":8515,\"start\":null,\"end\":null"
    val seen = mutableListOf<ReadProgress>()
    val s = runBlocking {
      readWithAi(long, cats, { seen += it }) { m ->
        answer(Regex("(?m)^(?:\\(next part\\) )?(\\d+): ").findAll(m[1].content).joinToString(",") { it.groupValues[1].toInt().let { l -> """{"l":$l,"d":"2026-11-02","p":"Shop","a":${l + 1},"c":false,"b":null,"k":null,"t":null}""" } }, none)
      }
    }
    assertEquals(130, s.lines.size)
    assertEquals(listOf(ReadProgress(0, 3, 0), ReadProgress(3, 3, 130)), listOf(seen.first(), seen.last()))
    assertNull(s.problem)
    var asked = 0
    assertThrows(Exception::class.java) { runBlocking { readWithAi(bank, cats) { asked++; "sorry" } } }
    assertEquals(2, asked)
    asked = 0
    assertThrows(AiHttpException::class.java) { runBlocking { readWithAi(bank, cats) { asked++; throw AiHttpException(401, "Wrong key") } } }
    assertEquals(1, asked)
  }
}
