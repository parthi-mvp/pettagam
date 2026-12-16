package com.pettagam.app.budget

import kotlin.math.floor
import kotlin.math.max

// Budget maths for one month (unit-tested in BudgetTest).

/** At or past this share of the limit, a budget is "near" (amber). */
const val NEAR = 0.8

data class BudgetStatus(
  /** "ok" | "near" | "over" */
  val state: String,
  val limit: Double,
  val spent: Double,
  /** Share of the limit used (can pass 1). */
  val used: Double,
  /** Left to spend (0 once over). */
  val remaining: Double,
  /** How far over the limit (0 while under). */
  val over: Double,
  /** Days left in the month including today; 0 for a past month. */
  val daysLeft: Int,
  /** What can still be spent per remaining day (0 once over or for a past month). */
  val perDay: Double,
  /** Month-end spend at the current daily pace (the month total for a past month). */
  val projected: Double,
  /** Projected overspend while still under budget (0 if the pace fits). */
  val projectedOver: Double,
)

/**
 * `start` / `end` bound the month (end exclusive, epoch ms); `now` decides how much of it is gone.
 * The pace only counts once a few days have passed, so day 1 doesn't project a wild total.
 */
fun budgetStatus(limit: Double, spent: Double, start: Long, end: Long, now: Long): BudgetStatus {
  val day = 86_400_000.0
  val totalDays = Math.round((end - start) / day).toInt()
  val elapsedDays = if (now >= end) totalDays else if (now < start) 0 else floor((now - start) / day).toInt() + 1
  val daysLeft = max(0, totalDays - elapsedDays + if (now < end && now >= start) 1 else 0)
  val used = if (limit > 0) spent / limit else 0.0
  val remaining = max(0.0, limit - spent)
  val over = max(0.0, spent - limit)
  val projected = if (elapsedDays >= 5 && now < end) spent / elapsedDays * totalDays else spent
  return BudgetStatus(
    state = if (spent > limit) "over" else if (used >= NEAR) "near" else "ok",
    limit = limit,
    spent = spent,
    used = used,
    remaining = remaining,
    over = over,
    daysLeft = daysLeft,
    perDay = if (daysLeft > 0 && remaining > 0) remaining / daysLeft else 0.0,
    projected = projected,
    projectedOver = if (spent <= limit && projected > limit) projected - limit else 0.0,
  )
}

/** Which line a new expense crossed, if any ("near" | "over"): drives the "80% used" / "over budget" toast. */
fun crossed(limit: Double, before: Double, after: Double): String? {
  if (before <= limit && after > limit) return "over"
  if (before < limit * NEAR && after >= limit * NEAR && after <= limit) return "near"
  return null
}
