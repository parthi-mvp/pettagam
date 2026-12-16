package com.pettagam.app.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class DrivePlanTest {
  private var n = 0
  private fun file(name: String, seq: Int? = null, t: String = "2026-11-06T10:00:00.000Z") =
    RemoteFile("f${++n}", name, t, if (seq != null) mapOf("seq" to seq.toString()) else null)
  private fun kinds(a: List<Action>) = a.map { "${it.type}:${it.device}:${it.seq ?: "-"}" }

  @Test fun namesLogFilesSortBySeqAndParseBack() {
    assertEquals("log-ab1-00000007.json", logName("ab1", 7))
    assertEquals(Parsed("log", "ab1", 7), parseName(file(logName("ab1", 7))))
    assertEquals(Parsed("snapshot", "ab1", 12), parseName(file(snapshotName("ab1"), 12)))
    assertEquals(Parsed("snapshot", "ab1", 0), parseName(file(snapshotName("ab1"))))
    assertNull(parseName(file("something-else.json")))
  }

  @Test fun aPhoneAlreadyFollowedOnlyItsNewChangeFilesInOrderOwnFilesSkipped() {
    val files = listOf(file(logName("b", 6)), file(logName("b", 5)), file(logName("me", 9)), file(snapshotName("b"), 4))
    assertEquals(listOf("log:b:5", "log:b:6"), kinds(planPull(files, "me", mapOf("b" to 4))))
  }

  @Test fun aPhoneSeenForTheFirstTimeItsSnapshotThenOnlyTheChangeFilesAfterIt() {
    val files = listOf(file(snapshotName("c"), 3), file(logName("c", 2)), file(logName("c", 3)), file(logName("c", 4)))
    assertEquals(listOf("snapshot:c:3", "log:c:4"), kinds(planPull(files, "me", emptyMap())))
  }

  @Test fun aGapTheSnapshotFirstEvenIfItDidNotChangeRecently() {
    val plan = planPull(listOf(file(logName("b", 31)), file(logName("b", 32))), "me", mapOf("b" to 10))
    assertEquals(listOf("snapshot:b:-", "log:b:31", "log:b:32"), kinds(plan))
    assertTrue("looked up by name", plan[0].type == "snapshot" && plan[0].file == null)
  }

  @Test fun nothingNewNothingToDo() {
    assertEquals(emptyList<Action>(), planPull(listOf(file(snapshotName("b"), 8)), "me", mapOf("b" to 8)))
  }

  @Test fun groupDevicesOneEntryPerPhoneNewestNameAndTimeHighestSeq() {
    val files = listOf(
      file(snapshotName("a"), 50, "2026-10-01T00:00:00.000Z"),
      file(logName("a", 61), null, "2026-11-05T00:00:00.000Z").copy(appProperties = mapOf("name" to "Pixel 9")),
      file(logName("b", 3), null, "2026-11-06T00:00:00.000Z"),
    )
    val ds = groupDevices(files)
    assertEquals(
      listOf(listOf("b", null, 3, 1), listOf("a", "Pixel 9", 61, 2)),
      ds.map { listOf(it.device, it.name, it.maxSeq, it.files.size) },
    )
  }

  @Test fun staleDevicesOnlyLongUnseenPhonesWhoseEveryChangeIsAlreadyHereNeverThisPhone() {
    val now = Instant.parse("2026-11-06T00:00:00.000Z").toEpochMilli()
    val old = "2026-01-01T00:00:00.000Z"
    val ds = groupDevices(listOf(file(logName("a", 9), null, old), file(logName("b", 9), null, old), file(logName("me", 1), null, old)))
    assertEquals(listOf("a"), staleDevices(ds, "me", mapOf("a" to 9, "b" to 8, "me" to 1), now).map { it.device })
    assertEquals("not stale yet", emptyList<DeviceInfo>(), staleDevices(ds, "me", mapOf("a" to 9), Instant.parse("2026-02-01T00:00:00.000Z").toEpochMilli()))
  }

  @Test fun listQueryAWellFormedDriveSearch() {
    for (q in listOf(listQuery(), listQuery("2026-11-06T10:00:00.000Z"))) {
      assertEquals(q, 0, q.count { it == '\'' } % 2)
      assertEquals(q, q.count { it == '(' }, q.count { it == ')' })
    }
    assertEquals("(name contains 'pettagam-' or name contains 'log-') and trashed = false", listQuery())
    assertTrue(listQuery("2026-11-06T10:00:00.000Z").endsWith(" and modifiedTime > '2026-11-06T10:00:00.000Z'"))
  }

  @Test fun ownFilesAReinstallFindsItsOwnSnapshotAndChangeFilesAndTheSeqToContinueFrom() {
    fun f(name: String, seq: Int? = null) = RemoteFile(name, name, "2026-11-07T00:00:00Z", if (seq != null) mapOf("seq" to seq.toString()) else null)
    val files = listOf(f("pettagam-pme1.json", 50), f("log-pme1-00000051.json"), f("log-pme1-00000052.json"), f("pettagam-other.json", 3), f("log-other-00000004.json"))
    val own = ownFiles(files, "pme1")
    assertEquals(52, own.seq)
    assertEquals(50, own.snapshot?.seq)
    assertEquals(listOf<Any?>("snap", 51, 52), own.actions.map { if (it.type == "snapshot") "snap" else it.seq })
    assertTrue(own.actions.all { it.device == "pme1" })
    assertEquals(OwnFiles(null, null, emptyList()), ownFiles(files, "nobody"))
  }
}
