package com.pettagam.app.budget

import com.pettagam.app.db.Db
import com.pettagam.app.db.Transaction
import com.pettagam.app.db.str
import com.pettagam.app.lib.calendarOf
import com.pettagam.app.lib.localTime
import com.pettagam.app.lib.money
import java.util.Calendar

/** kind: "near" | "over" */
data class BudgetAlert(val kind: String, val text: String)

/**
 * After an expense is saved: did it push a budget past 80% or over? Only the save that crosses a
 * line says so (not every save after it). A category budget wins over the overall one.
 */
suspend fun budgetAlert(db: Db, date: Long, categoryId: String?, previous: Transaction?, amount: Double): BudgetAlert? {
  val d = calendarOf(date)
  val start = localTime(d.get(Calendar.YEAR), d.get(Calendar.MONTH), 1)
  val end = localTime(d.get(Calendar.YEAR), d.get(Calendar.MONTH) + 1, 1)
  val budgets = listBudgets(db)
  if (budgets.isEmpty()) return null
  val spend = monthSpend(db, start, end)
  // What this save added: the new amount, minus the old one when an expense in the same month and
  // category was only edited.
  fun samePlace(cat: String?) =
    previous != null && previous.type == "expense" && previous.date >= start && previous.date < end && (cat == null || previous.categoryId == cat)
  fun added(cat: String?) = amount - if (samePlace(cat)) previous!!.amount else 0.0

  val cat = if (categoryId != null) budgets.find { it.categoryId == categoryId } else null
  if (cat != null) {
    val after = spend.byCategory[categoryId] ?: 0.0
    val hit = crossed(cat.amount, after - added(categoryId), after)
    if (hit != null) {
      val name = db.first("SELECT name FROM categories WHERE id = ?", listOf(categoryId))?.str("name") ?: "This category"
      return BudgetAlert(hit, if (hit == "over") "$name is ${money(after - cat.amount)} over budget" else "You’ve used ${Math.round(after / cat.amount * 100)}% of $name")
    }
  }
  val overall = budgets.find { it.categoryId == null }
  if (overall != null) {
    val hit = crossed(overall.amount, spend.total - added(null), spend.total)
    if (hit != null) {
      return BudgetAlert(
        hit,
        if (hit == "over") "${money(spend.total - overall.amount)} over your monthly budget"
        else "You’ve used ${Math.round(spend.total / overall.amount * 100)}% of your monthly budget",
      )
    }
  }
  return null
}
