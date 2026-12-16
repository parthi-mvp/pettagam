package com.pettagam.app.ai

import com.pettagam.app.db.Db
import com.pettagam.app.db.migrate
import com.pettagam.app.lib.monthRange
import com.pettagam.app.reports.categoryBreakdown
import com.pettagam.app.reports.monthlyTrend
import com.pettagam.app.reports.netWorth
import com.pettagam.app.reports.topMerchants
import com.pettagam.app.sync.mergeIn
import com.pettagam.app.sync.sealedOf
import com.pettagam.app.sync.unlockBackupFile
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The assistant's lookups on the real database code and the demo backup: their numbers must be the Reports screen's. */
class LookupsTest {
  private val now = SimpleDateFormat("yyyy-MM-dd HH", Locale.ENGLISH).parse("2026-12-16 21")!!.time

  private fun withData(block: suspend (Db) -> Unit) = runBlocking {
    val db = Db.open(":memory:")
    migrate(db)
    val file = JSONObject(javaClass.classLoader!!.getResource("expo-backup.json")!!.readText())
    mergeIn(db, unlockBackupFile(sealedOf(file), "test-password-123"))
    block(db)
  }

  private fun day(ms: Long) = SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH).format(Date(ms))
  private fun args(from: Long, to: Long, vararg p: Pair<String, Any>) = JSONObject().put("type", "expense").put("from", day(from)).put("to", day(to - 1)).apply { p.forEach { put(it.first, it.second) } }
  private fun JSONObject.rows() = getJSONArray("rows").mapObjects { it.getString("name") to it.getLong("total") }

  @Test fun numbersMatchTheReports() = withData { db ->
    val l = Lookups(db, transactions = false, notes = false, now = now)
    for (offset in listOf(0, -1, -3)) {
      val (start, end) = monthRange(offset, now)
      val cats = categoryBreakdown(db, start, end)
      val r = JSONObject(l.run("query_money", args(start, end, "group_by" to "category", "limit" to 40)))
      assertEquals(Math.round(cats.sumOf { it.total }), r.getLong("total"))
      assertEquals(cats.associate { it.name to Math.round(it.total) }, r.rows().toMap())
      val m = JSONObject(l.run("query_money", args(start, end, "group_by" to "merchant", "limit" to 5)))
      assertEquals(topMerchants(db, start, end, 5).map { Math.round(it.total) }, m.rows().map { it.second })
      // Days and months add up to the same total (time zone of the grouping = time zone of the range).
      val days = JSONObject(l.run("query_money", args(start, end, "group_by" to "day")))
      assertTrue(days.rows().all { it.first.startsWith(day(start).take(7)) })
      assertEquals("every day up to today, no gaps", if (offset == 0) 16 else ((end - start) / 86_400_000L).toInt(), days.rows().size)
      assertTrue(kotlin.math.abs(r.getLong("total") - days.rows().sumOf { it.second }) <= days.rows().size / 2)
    }
    val (from, _) = monthRange(-5, now)
    val (_, to) = monthRange(0, now)
    val flow = JSONObject(l.run("money_in_out", JSONObject().put("from", day(from)).put("to", day(to - 1))))
    val trend = monthlyTrend(db, 6, now)
    assertEquals(trend.map { it.label to Math.round(it.expense) }, flow.rows())
    val byMonth = JSONObject(l.run("query_money", args(from, to, "group_by" to "month")))
    assertEquals(flow.rows(), byMonth.rows())
    assertEquals(Math.round(netWorth(db).net), JSONObject(l.run("accounts_and_net_worth", JSONObject())).getLong("net_worth"))
    for (t in listOf("bills_and_subscriptions", "investments", "goals")) assertTrue(t, JSONObject(l.run(t, JSONObject())).getJSONArray("rows").length() > 0)
    assertTrue(JSONObject(l.run("budgets", JSONObject().put("month", "2026-12"))).getJSONArray("rows").length() > 0)
  }

  @Test fun privateThingsStayPrivate() = withData { db ->
    val (start, end) = monthRange(-1, now)
    val closed = Lookups(db, transactions = false, notes = false, now = now)
    assertTrue(JSONObject(closed.run("list_transactions", args(start, end))).has("error"))
    assertFalse(toolSpecs(false).toString().contains("list_transactions"))
    val open = Lookups(db, transactions = true, notes = true, now = now).run("list_transactions", args(start, end, "limit" to 50))
    assertTrue(JSONObject(open).getJSONArray("rows").length() > 0)
    assertFalse("no bank SMS text", open.contains("Not you?") || open.contains("debited", true))
    assertFalse("no long digit runs but dates and amounts", JSONObject(open).getJSONArray("rows").mapObjects { it.getString("name") + it.optString("note") + it.optString("account") }.any { Regex("\\d{4,}").containsMatchIn(it) })
  }

  @Test fun badArgumentsGoBackToTheModel() = withData { db ->
    val l = Lookups(db, transactions = false, notes = false, now = now)
    for (a in listOf(
      JSONObject(), JSONObject().put("type", "expense").put("from", "soon").put("to", "2026-12-01"),
      JSONObject().put("type", "expense").put("from", "2026-12-02").put("to", "2026-12-01"),
      JSONObject().put("type", "expense").put("from", "2026-12-01").put("to", "2026-12-02").put("category", "'; DROP TABLE transactions; --"),
    )) assertTrue(a.toString(), JSONObject(l.run("query_money", a)).has("error"))
    assertTrue(JSONObject(l.run("make_report", JSONObject().put("title", "x"))).has("error"))
  }

  /** A scripted AI: looks up twice, makes a report with one wrong reference, corrects it, then answers. */
  @Test fun conversationEndsInAReportFilledFromTheData() = withData { db ->
    val (start, end) = monthRange(0, now)
    val (from, _) = monthRange(-5, now)
    fun call(id: String, name: String, a: JSONObject) = JSONObject().put("id", id).put("type", "function").put("function", JSONObject().put("name", name).put("arguments", a.toString()))
    fun calls(vararg c: JSONObject) = JSONObject().put("role", "assistant").put("content", JSONObject.NULL).put("tool_calls", JSONArray(c.toList()))
    fun report(ref: String) = JSONObject().put("title", "December spending").put("period", "December 2026")
      .put("figures", JSONArray().put(JSONObject().put("label", "Spent").put("ref", ref)).put(JSONObject().put("label", "Could save").put("value", 2500)))
      .put("charts", JSONArray().put(JSONObject().put("title", "Where it went").put("type", "shares").put("ref", "r1.rows")).put(JSONObject().put("title", "In and out").put("type", "flow").put("ref", "r2.rows")))
      .put("findings", JSONArray().put("Rent is the largest part.")).put("suggestions", JSONArray().put("Cap eating out."))
    val script = ArrayDeque(
      listOf(
        calls(call("a", "query_money", args(start, end, "group_by" to "category")), call("b", "money_in_out", JSONObject().put("from", day(from)).put("to", day(end - 1)))),
        calls(call("c", "make_report", report("r9.total"))),
        calls(call("d", "make_report", report("r1.total"))),
        JSONObject().put("role", "assistant").put("content", "Your report is ready."),
      ),
    )
    val messages = JSONArray().put(JSONObject().put("role", "user").put("content", "Report on this month"))
    val steps = mutableListOf<String>()
    val turn = talk(messages, toolSpecs(false), Lookups(db, false, false, now), { steps += it }) { script.removeFirst() }
    assertEquals("Your report is ready.", turn.text)
    val r = turn.report
    assertNotNull(r)
    val cats = categoryBreakdown(db, start, end)
    assertEquals(Math.round(cats.sumOf { it.total }).toDouble(), r!!.figures[0].value, 0.0)
    assertFalse(r.figures[0].estimate)
    assertTrue("the AI's own number is marked", r.figures[1].estimate)
    assertEquals(cats[0].name, r.charts[0].points[0].label)
    assertEquals(cats[0].color, r.charts[0].points[0].color)
    assertTrue(r.charts[1].points.any { (it.value2 ?: 0.0) > 0 })
    assertTrue("every call is answered", messages.mapObjects { it }.filter { it.optString("role") == "tool" }.map { it.getString("tool_call_id") } == listOf("a", "b", "c", "d"))
    assertTrue(steps.first().startsWith("Checking spending"))
  }
}
