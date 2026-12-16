package com.pettagam.app.lib

import java.util.Calendar
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

// Savings-goal maths (unit-tested in GoalTest).

data class GoalProgress(
  val saved: Double,
  val left: Double,
  val share: Double,
  /** Whole months until the target date (at least 1 while it's ahead), null without a date. */
  val monthsLeft: Int?,
  /** Needed each month to get there on time, null without a date or when reached. */
  val perMonth: Double?,
  /** Date has passed and it isn't reached. */
  val late: Boolean,
)

fun goalProgress(target: Double, saved: Double, targetDate: Long?, now: Long = System.currentTimeMillis()): GoalProgress {
  val have = max(saved, 0.0)
  val left = max(target - have, 0.0)
  val share = if (target > 0) min(have / target, 1.0) else 0.0
  if (targetDate == null) return GoalProgress(have, left, share, null, null, false)
  val d = calendarOf(targetDate)
  val n = calendarOf(now)
  val months = (d.get(Calendar.YEAR) - n.get(Calendar.YEAR)) * 12 + (d.get(Calendar.MONTH) - n.get(Calendar.MONTH)) +
    (if (d.get(Calendar.DAY_OF_MONTH) >= n.get(Calendar.DAY_OF_MONTH)) 0 else -1)
  val late = targetDate < now && left > 0
  val monthsLeft = if (late) 0 else max(months, 1)
  return GoalProgress(have, left, share, monthsLeft, if (left > 0 && !late) ceil(left / monthsLeft) else null, late)
}
