package com.pettagam.app.ai

import com.pettagam.app.budget.budgetOverview
import com.pettagam.app.db.Db
import com.pettagam.app.db.goalOf
import com.pettagam.app.lib.calendarOf
import com.pettagam.app.lib.monthRange
import com.pettagam.app.reports.categoryBreakdown
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** A question worth asking, with its icon. */
data class Suggestion(val question: String, val icon: String)

/** Questions that fit this person's own month, worked out on the phone; nothing is sent until one is tapped. */
suspend fun suggestions(db: Db, now: Long = System.currentTimeMillis()): List<Suggestion> {
  val (start, end) = monthRange(0, now)
  val before = monthRange(-1, now)
  fun month(ms: Long) = SimpleDateFormat("MMMM", Locale.ENGLISH).format(Date(ms))
  val cats = categoryBreakdown(db, start, end)
  val risky = budgetOverview(db, start, end, now).categories.firstOrNull { it.status.state != "ok" }?.category?.name
  val goal = db.all("SELECT * FROM goals WHERE deleted = 0 ORDER BY target_date IS NULL, target_date").map(::goalOf).firstOrNull { it.saved < it.target }
  return listOfNotNull(
    Suggestion("Make a report on my ${month(start)} spending", "pie"),
    Suggestion("Add an expense", "plus"),
    if (db.first("SELECT 1 FROM budgets WHERE deleted = 0 LIMIT 1") == null) Suggestion("Set a monthly budget", "pie") else null,
    risky?.let { Suggestion("Will I go over my $it budget?", "alert") },
    cats.firstOrNull { it.id != null }?.let { Suggestion("Why is ${it.name} my biggest spend?", it.icon ?: "bag") },
    goal?.let { Suggestion("Am I on track for ${it.name}?", "trend") },
    Suggestion(if (cats.isEmpty()) "How did ${month(before.start)} go?" else "How does ${month(start)} compare with ${month(before.start)}?", "calendar"),
    Suggestion("Where can I cut back?", "bulb"),
    Suggestion("Which subscriptions am I paying for?", "repeat"),
    Suggestion("How are my investments doing?", "trend"),
    Suggestion("What’s my net worth?", "bank"),
  ).distinctBy { it.question }
}

fun greeting(now: Long = System.currentTimeMillis()): String = when (calendarOf(now).get(Calendar.HOUR_OF_DAY)) {
  in 4..11 -> "Good morning"
  in 12..16 -> "Good afternoon"
  else -> "Good evening"
}
