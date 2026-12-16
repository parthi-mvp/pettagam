package com.pettagam.app.budget

import com.pettagam.app.db.Budget
import com.pettagam.app.db.Category
import com.pettagam.app.db.Db
import com.pettagam.app.db.budgetOf
import com.pettagam.app.db.categoryOf
import com.pettagam.app.db.dbl
import com.pettagam.app.db.str
import com.pettagam.app.lib.monthRange
import kotlin.math.ceil
import kotlin.math.max

data class CategoryBudget(val budget: Budget, val category: Category?, val status: BudgetStatus)
data class OverallBudget(val budget: Budget, val status: BudgetStatus)
data class BudgetOverview(
  val overall: OverallBudget?,
  val categories: List<CategoryBudget>,
  /** All expense spending in the month (with or without a budget). */
  val spent: Double,
)

/** Per category id (null = uncategorised) and the total. */
data class MonthSpend(val byCategory: Map<String?, Double>, val total: Double)

/** Expenses only: transfers (card bills, ATM to Cash) and income never count against a budget. */
suspend fun monthSpend(db: Db, start: Long, end: Long): MonthSpend {
  val rows = db.all(
    """SELECT category_id, SUM(amount) AS total FROM transactions
     WHERE deleted = 0 AND type = 'expense' AND date >= ? AND date < ? GROUP BY category_id""",
    listOf(start, end),
  )
  return MonthSpend(rows.associate { it.str("category_id") to (it.dbl("total") ?: 0.0) }, rows.sumOf { it.dbl("total") ?: 0.0 })
}

suspend fun listBudgets(db: Db) = db.all("SELECT * FROM budgets WHERE deleted = 0").map(::budgetOf)

private val RISK = mapOf("over" to 0, "near" to 1, "ok" to 2)

/** Every budget for the month with its status; categories most at risk first. */
suspend fun budgetOverview(db: Db, start: Long, end: Long, now: Long = System.currentTimeMillis()): BudgetOverview {
  val budgets = listBudgets(db)
  val spend = monthSpend(db, start, end)
  val categories = db.all("SELECT * FROM categories").map(::categoryOf)
  val overallBudget = budgets.find { it.categoryId == null }
  val categories_ = budgets
    .filter { it.categoryId != null }
    .map { b -> CategoryBudget(b, categories.find { it.id == b.categoryId }, budgetStatus(b.amount, spend.byCategory[b.categoryId] ?: 0.0, start, end, now)) }
    .filter { it.category != null && it.category.deleted == 0 }
    .sortedWith(compareBy<CategoryBudget> { RISK.getValue(it.status.state) }.thenByDescending { it.status.used })
  return BudgetOverview(
    overall = overallBudget?.let { OverallBudget(it, budgetStatus(it.amount, spend.total, start, end, now)) },
    categories = categories_,
    spent = spend.total,
  )
}

/** Average monthly spend per expense category over the last `months` full months (for suggestions and hints). */
suspend fun averageSpend(db: Db, months: Int = 3): MonthSpend {
  val from = monthRange(-months).start
  val to = monthRange(0).start
  val rows = db.all(
    """SELECT category_id, SUM(amount) AS total FROM transactions
     WHERE deleted = 0 AND type = 'expense' AND date >= ? AND date < ? GROUP BY category_id""",
    listOf(from, to),
  )
  return MonthSpend(rows.associate { it.str("category_id") to (it.dbl("total") ?: 0.0) / months }, rows.sumOf { it.dbl("total") ?: 0.0 } / months)
}

/** Friendly round number for a suggested budget: up to the next ₹500 (₹100 under ₹2,000). */
fun roundBudget(n: Double): Double {
  val step = if (n < 2000) 100.0 else 500.0
  return max(step, ceil(n / step) * step)
}
