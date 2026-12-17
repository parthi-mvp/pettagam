package com.pettagam.app.lib

import com.pettagam.app.db.Account
import com.pettagam.app.db.Category
import com.pettagam.app.db.Db
import com.pettagam.app.db.Transaction
import com.pettagam.app.db.Vehicle
import com.pettagam.app.db.getTransaction
import com.pettagam.app.db.getVehicle
import com.pettagam.app.db.listTransactions
import com.pettagam.app.db.migrate
import com.pettagam.app.db.save
import com.pettagam.app.db.setSetting
import com.pettagam.app.db.getSetting
import com.pettagam.app.db.softDelete
import com.pettagam.app.db.vehicleHint
import com.pettagam.app.reminders.ReminderPrefs
import com.pettagam.app.reminders.collectDues
import com.pettagam.app.reminders.planReminders
import com.pettagam.app.sync.buildSnapshot
import com.pettagam.app.sync.mergeIn
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class GarageTest {
  private val now = localTime(2026, 11, 17, 12) // 17 Dec, noon
  private fun db() = runBlocking { Db.open(":memory:").also { migrate(it) } }

  @Test fun aPaperSaysWhereItStands() {
    fun line(p: Paper, d: Int) = paperLine(p, localTime(2026, 11, d), now)
    assertEquals("Expired 1 day ago", line(Paper.Puc, 16))
    assertEquals("Expires today", line(Paper.Puc, 17))
    assertEquals("Expires in 30 days", line(Paper.Insurance, 47))
    assertEquals("Valid till 17 Jan 2027", line(Paper.Insurance, 48))
    assertEquals("Overdue by 2 days", line(Paper.Service, 15))
  }

  @Test fun aTileSaysItInAWord() {
    assertEquals(listOf("Add date", "Expired", "Ends today", "1 day left", "30 days left", "Active"), listOf(null, 16, 17, 18, 47, 48).map { d -> paperWord(d?.let { localTime(2026, 11, it) }, now) })
  }

  @Test fun renewingInTimeKeepsTheDayLateStartsToday() {
    assertEquals(localTime(2027, 11, 25), nextPaperDate(Paper.Insurance, localTime(2026, 11, 25), now))
    assertEquals(localTime(2027, 11, 17), nextPaperDate(Paper.Insurance, localTime(2026, 5, 1), now))
  }

  @Test fun platesReadLikePlates() {
    assertEquals(listOf("TN 09 AB 1234", "22 BH 1234 AA", "DL 3 C 12", "TEMP 12", ""), listOf("tn09ab1234", "22-bh-1234-aa", "dl3c12", "temp  12", " ").map(::plate))
  }

  @Test fun remindsAMonthAWeekAndOnTheDay() = runBlocking {
    val db = db()
    save(db, Vehicle(id = "v", name = "Swift", insuranceUntil = localTime(2027, 0, 20), pucUntil = localTime(2026, 11, 1), serviceOn = localTime(2026, 11, 24)))
    val plan = planReminders(collectDues(db, now), ReminderPrefs(enabled = true, daysBefore = 2, hour = 9, bills = false), now)
    assertEquals(
      listOf("Swift insurance expires in 30 days", "Swift service is due today", "Swift insurance expires in 7 days", "Swift insurance expires today"),
      plan.map { it.title },
    )
    assertEquals("on 20 Jan", plan[0].body)
    assertEquals("/vehicle?id=v", plan[0].url)
  }

  @Test fun aSeparateThirdPartyPolicyIsItsOwnPaper() = runBlocking {
    val db = db()
    save(db, Vehicle(id = "v", name = "Punch", insurer = "Acko", insuranceUntil = localTime(2027, 5, 1)).with(Paper.ThirdParty, localTime(2026, 11, 24)).copy(thirdPartyInsurer = "IFFCO Tokio"))
    val v = getVehicle(db, "v")!!
    assertEquals(listOf("Acko", "IFFCO Tokio"), POLICIES.map { v.insurerOf(it) })
    assertEquals(listOf(Paper.ThirdParty), papersDue(listOf(v), now).map { it.paper })
    val plan = planReminders(collectDues(db, now), ReminderPrefs(enabled = true, daysBefore = 2, hour = 9, bills = true), now)
    assertEquals(listOf("Punch third-party insurance expires today"), plan.map { it.title })
  }

  @Test fun costsAreToldByWordsThenByCategory() = runBlocking {
    val db = db()
    save(db, Account(id = "a", name = "a", type = "bank"))
    save(db, Vehicle(id = "v", name = "Swift"))
    suspend fun spend(merchant: String, cat: String, amount: Double, note: String? = null) =
      save(db, Transaction(accountId = "a", type = "expense", amount = amount, date = 1, merchant = merchant, note = note, categoryId = cat, vehicleId = "v"))
    spend("Indian Oil", "cat-fuel-transport", 3000.0)
    spend("NETC FASTag", "cat-fuel-transport", 200.0)
    spend("Maruti", "cat-fuel-transport", 5000.0, "Swift Service")
    spend("Acko", "cat-insurance", 9000.0, "with service cover")
    spend("Traffic police", "cat-others", 500.0)
    save(db, Transaction(accountId = "a", type = "expense", amount = 1.0, date = 1, merchant = "Swiggy"))
    val split = costSplit(listTransactions(db, vehicleId = "v"))
    assertEquals(listOf("Insurance" to 9000.0, "Service and repairs" to 5000.0, "Fuel & Transport" to 3000.0, "Fines" to 500.0, "Tolls and parking" to 200.0), split.map { it.name to it.total })
    assertEquals("v" to null, vehicleHint(db, "indian oil ") to vehicleHint(db, "Swiggy"))
    softDelete(db, "vehicles", "v")
    assertEquals(null, vehicleHint(db, "Indian Oil"))
  }

  @Test fun vehiclesAndTheirEntriesReachAnotherPhone() = runBlocking {
    val (one, two) = db() to db()
    setSetting(one, "device_id", "one")
    setSetting(two, "device_id", "two")
    save(one, Vehicle(id = "v", name = "Swift", pucUntil = 5))
    // The other phone got this entry from a version that didn't know vehicles.
    val t = Transaction(id = "t", accountId = "a", type = "expense", amount = 10.0, date = 1, vehicleId = "v")
    save(one, t)
    val snap = buildSnapshot(one, "one")
    mergeIn(two, snap.copy(tables = snap.tables - "vehicles" + ("transactions" to snap.tables["transactions"]!!.map { it - "vehicle_id" })))
    assertEquals(null, getTransaction(two, "t")!!.vehicleId)
    // After its update it reads the backup again.
    two.exec("DROP TABLE vehicles; ALTER TABLE transactions DROP COLUMN vehicle_id; PRAGMA user_version = 4")
    setSetting(two, "drive_applied", "{}")
    migrate(two)
    assertEquals(null, getSetting(two, "drive_applied"))
    mergeIn(two, snap)
    assertEquals("v", getTransaction(two, "t")!!.vehicleId)
    assertEquals(5L, getVehicle(two, "v")!!.pucUntil)
  }
}
