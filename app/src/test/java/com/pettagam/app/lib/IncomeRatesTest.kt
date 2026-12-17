package com.pettagam.app.lib

import com.pettagam.app.db.Account
import com.pettagam.app.db.Db
import com.pettagam.app.db.EntryInput
import com.pettagam.app.db.Investment
import com.pettagam.app.db.Transaction
import com.pettagam.app.db.getInvestment
import com.pettagam.app.db.holdingOf
import com.pettagam.app.db.linkTransaction
import com.pettagam.app.db.listInvestmentEntries
import com.pettagam.app.db.migrate
import com.pettagam.app.db.recordIncome
import com.pettagam.app.db.refreshInvestments
import com.pettagam.app.db.save
import com.pettagam.app.db.saveEntry
import com.pettagam.app.invest.npsMatches
import com.pettagam.app.invest.npsName
import com.pettagam.app.reminders.collectDues
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IncomeRatesTest {
  private fun d(y: Int, m: Int, day: Int) = localTime(y, m - 1, day)
  private val now = d(2026, 12, 17)
  private fun days(l: List<Long>) = l.map(::toInputDate)

  // ---- Official rates

  @Test fun ppfMatchesThePublishedFigures() {
    // ₹1.5 lakh each April for 15 years at 7.1%: every PPF calculator says ₹40,68,209.
    val flat = RateBook(5, listOf(0L to 7.1))
    assertEquals(4068209.0, yearlyCredited((2010..2024).map { CashFlow(150000.0, d(it, 4, 3)) }, flat, d(2025, 4, 1)), 2.0)
  }

  @Test fun ppfUsesEachYearsRateAndTheFifthOfTheMonth() {
    val b = rateBook("ppf", 7.1, null)!! // today's rate typed in is no different from leaving it empty
    val early = yearlyCredited((2016..2025).map { CashFlow(150000.0, d(it, 4, 5)) }, b, d(2026, 4, 1))
    val late = yearlyCredited((2016..2025).map { CashFlow(150000.0, d(it, 4, 6)) }, b, d(2026, 4, 1))
    assertEquals(2250310.0, early, 1.0)
    assertEquals(2237239.0, late, 1.0)
    // Money out on the 20th earns nothing that month: 1,00,000 for March, then 40,000 for April.
    val out = yearlyCredited(listOf(CashFlow(100000.0, d(2026, 3, 1)), CashFlow(-60000.0, d(2026, 4, 20))), b, d(2026, 5, 1))
    assertEquals(40000 + Math.round(100000 * 7.1 / 1200) + (40000 + 592) * 7.1 / 1200, out, 0.01)
  }

  @Test fun aRateTheAppDoesNotKnowYet() {
    assertEquals(listOf(8.0, 7.1), rateBook("ppf", null, null)!!.let { listOf(it.at(d(2019, 1, 1)), it.at(now)) })
    assertEquals("a change from a date", listOf(8.0, 7.1, 7.4), rateBook("ppf", 7.4, d(2027, 1, 1))!!.let { listOf(it.at(d(2019, 1, 1)), it.at(now), it.at(d(2027, 2, 1))) })
    assertEquals("a trust's own, all along", listOf(8.5, 8.5), rateBook("epf", 8.5, null)!!.let { listOf(it.at(d(2019, 1, 1)), it.at(now)) })
    assertNull(rateBook("fd", 7.0, null))
    assertEquals(listOf(7.1, 8.2, 8.25, null), listOf("ppf", "ssy", "epf", "nsc").map(::officialRate))
  }

  @Test fun epfEarnsFromTheNextMonth() {
    val v = yearlyCredited(listOf(CashFlow(12000.0, d(2026, 4, 1))), rateBook("epf", null, null)!!, d(2026, 6, 1))
    assertEquals(12000 + 12000 * 8.25 / 1200, v, 0.01)
  }

  // ---- Income

  @Test fun theUsualPayment() {
    assertEquals(5550.0, usualIncome("po_mis", 900000.0, 7.4, 1)!!, 0.0)
    assertEquals(20500.0, usualIncome("scss", 1000000.0, 8.2, 3)!!, 0.0)
    assertEquals(7713.59, usualIncome("po_td", 100000.0, 7.5, 12)!!, 0.01) // the post office's own ₹7,714
    assertEquals(1250.0, usualIncome("sgb", 100000.0, null, 6)!!, 0.0)
    assertNull(usualIncome("real_estate", 100000.0, 5.0, 1))
    assertEquals(50000.0, incomePrincipal(52000.0, 50.0, listOf("Face value" to "₹1,000")), 0.0)
  }

  @Test fun thePlanStartsWithTheNextOne() {
    val mis = incomePlan("po_mis", null, 900000.0, 7.4, d(2025, 6, 10), d(2030, 6, 10), now)!!
    assertEquals(listOf("10/01/2027", "10/06/2030"), days(listOf(mis.next, mis.last!!)))
    assertEquals("01/01/2027", toInputDate(incomePlan("scss", null, 100000.0, 8.2, d(2024, 2, 20), null, now)!!.next))
    assertNull("kept in the deposit", incomePlan("fd", "cumulative", 100000.0, 7.0, d(2026, 1, 1), null, now))
    assertEquals(3, incomePlan("fd", "quarterly", 100000.0, 7.0, d(2026, 1, 1), null, now)!!.every)
    assertNull("a bond without a coupon", incomePlan("bond", null, 100000.0, null, d(2026, 1, 1), null, now))
    assertEquals(18000.0, incomePlan("real_estate", null, 0.0, null, null, null, now, amount = 18000.0)!!.amount, 0.0)
  }

  @Test fun missedOnesAreFoundOnce() {
    val p = Schedule(5550.0, 1, d(2026, 9, 10))
    assertEquals(listOf("10/10/2026", "10/12/2026"), days(missedIncome(p, listOf(d(2026, 9, 12), d(2026, 11, 8)), now)))
    assertEquals(emptyList<Long>(), missedIncome(Schedule(1.0, 1, d(2026, 12, 18)), emptyList(), now))
  }

  @Test fun postOfficeDepositNoLongerCompounds() {
    val inv = Investment(id = "t", type = "po_td", name = "t", interestRate = 7.5, startDate = d(2021, 12, 17))
    assertEquals(100000.0, holdingOf(inv, listOf(com.pettagam.app.db.InvestmentEntry(investmentId = "t", kind = "buy", date = d(2021, 12, 17), amount = 100000.0)), now).value, 0.0)
  }

  // ---- Units

  @Test fun bonusAndSplitKeepTheCostAndTheValue() {
    val buy = Flow("buy", d(2026, 1, 1), 10000.0, 10.0)
    val split = holding(listOf(buy, Flow("split", d(2026, 2, 1), 0.0, 5.0)), true, now = now)
    assertEquals(listOf(50.0, 10000.0, 10000.0, 200.0), listOf(split.units, split.invested, split.value, split.price))
    val bonus = holding(listOf(buy, Flow("bonus", d(2026, 2, 1), 0.0, 10.0), Flow("sell", d(2026, 3, 1), 6000.0, 10.0)), true, now = now)
    assertEquals(listOf(10.0, 5000.0, 1000.0), listOf(bonus.units, bonus.invested, bonus.realised))
    assertEquals(20.0 * 700, holding(listOf(buy, Flow("bonus", d(2026, 2, 1), 0.0, 10.0)), true, live = LivePrice(700.0, now), now = now).value, 0.0)
    val ulip = holding(listOf(Flow("contribution", d(2026, 1, 1), 10000.0, 100.0), Flow("charge", d(2026, 2, 1), 0.0, 2.0)), true, now = now)
    assertEquals(listOf(98.0, 10000.0, 9800.0), listOf(ulip.units, ulip.invested, ulip.value))
  }

  @Test fun moneyWithoutUnitsStillCounts() {
    // An NPS from before units were kept, with one new contribution that has them.
    val h = holding(listOf(Flow("contribution", d(2025, 1, 1), 50000.0), Flow("contribution", d(2026, 1, 1), 5000.0, 100.0)), true, live = LivePrice(60.0, now), now = now)
    assertEquals(56000.0, h.value, 0.0)
  }

  @Test fun purityAndSchemeSearch() {
    assertEquals(listOf(1.0, 0.75, 0.925, 1.0), listOf("24K", "18K", "925", null).map(::purityFactor))
    assertEquals("HDFC SCHEME E - TIER I POP", npsName("NPS TRUST- A/C HDFC PENSION FUND MANAGEMENT LIMITED SCHEME E - TIER I POP"))
    assertEquals("SBI SCHEME - CENTRAL GOVT", npsName("SBI PENSION FUND SCHEME - CENTRAL GOVT"))
    val e = "HDFC PENSION FUND MANAGEMENT LIMITED SCHEME E - TIER I POP"
    assertTrue(npsMatches("hdfc e tier i", e))
    assertFalse(npsMatches("hdfc e tier ii", e))
    assertFalse(npsMatches("sbi e", e))
  }

  // ---- In the database

  @Test fun incomeNeverEatsThePrincipal() = runBlocking {
    val db = Db.open(":memory:")
    migrate(db)
    save(db, Account(id = "bank", name = "bank", type = "bank"))
    save(db, Investment(id = "mis", type = "po_mis", name = "MIS", interestRate = 7.4, startDate = d(2026, 6, 10), maturityDate = d(2031, 6, 10)))
    saveEntry(db, getInvestment(db, "mis")!!, EntryInput(kind = "buy", date = d(2026, 6, 10), amount = 900000.0, units = null, note = null, accountId = null))
    save(db, com.pettagam.app.db.getInvestment(db, "mis")!!.copy(investedAmount = 900000.0))
    refreshInvestments(db)
    val inv = getInvestment(db, "mis")!!
    val plan = parseDetails(inv).income
    assertNotNull("set up by itself", plan)
    assertEquals(5550.0, plan!!.amount, 0.0)
    assertEquals("arrives", collectDues(db).single { it.key == "inc-mis" }.verb)

    // One whose bank credit is here, one without.
    save(db, Transaction(id = "t1", accountId = "bank", type = "income", amount = 5550.0, date = d(2026, 11, 11), source = "sms", smsHash = "h"))
    assertTrue(recordIncome(db, inv, d(2026, 11, 10), 5550.0))
    assertFalse(recordIncome(db, inv, d(2026, 12, 10), 5550.0))
    recordIncome(db, inv, d(2026, 12, 10), 5550.0) // a double tap
    val h = holdingOf(inv, listInvestmentEntries(db, "mis"), now)
    assertEquals(listOf(900000.0, 11100.0), listOf(h.invested, h.income))

    // "This is an investment" on a dividend, answered "Dividend".
    save(db, Transaction(id = "t2", accountId = "bank", type = "income", amount = 2000.0, date = now))
    linkTransaction(db, "t2", inv, payoutKind("stock"), null)
    assertEquals(900000.0, holdingOf(inv, listInvestmentEntries(db, "mis"), now).invested, 0.0)
  }

  @Test fun everyTypeKeepsItsIncomePlan() {
    val x = Details().apply { income = Schedule(5.0, 3, 10, 20); schedule = Schedule(7.0, 1, 11); npsScheme = "SM1"; rateFrom = 9 }
    val y = parseDetails(x.toString())
    assertEquals(listOf(Schedule(5.0, 3, 10, 20), Schedule(7.0, 1, 11), "SM1", 9L), listOf(y.income, y.schedule, y.npsScheme, y.rateFrom))
  }
}
