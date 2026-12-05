package app.anygoal.engine

import app.anygoal.model.*
import java.time.LocalDate

/** Pure functions: (vault, time, choice) -> new vault. Easy to test, no Android needed. */
object Decisions {
    const val MIN = 60_000L

    fun log(v: Vault, now: Long, d: Decision, taskId: String? = null, note: String? = null): Vault =
        v.copy(checkIns = v.checkIns + CheckIn(at = now, decision = d, taskId = taskId, note = note?.trim()?.takeIf { it.isNotEmpty() }))

    private fun mapTask(v: Vault, id: String, now: Long, f: (Task) -> Task): Vault =
        v.copy(tasks = v.tasks.map { if (it.id == id) f(it).copy(updatedAt = now) else it })

    // ---- goals ----

    fun addGoal(v: Vault, now: Long, title: String, why: String, startDate: String, days: Int): Vault {
        if (title.isBlank()) return v
        val g = Goal(title = title.trim(), why = why.trim(), startDate = startDate, days = days.coerceIn(1, MAX_PLAN_DAYS), createdAt = now, updatedAt = now)
        return v.copy(goals = v.goals + g)
    }

    fun updateGoal(v: Vault, now: Long, id: String, title: String, why: String, days: Int): Vault {
        if (title.isBlank()) return v
        return v.copy(
            goals = v.goals.map {
                if (it.id == id) it.copy(title = title.trim(), why = why.trim(), days = days.coerceIn(1, MAX_PLAN_DAYS), updatedAt = now) else it
            },
        )
    }

    fun deleteGoal(v: Vault, id: String): Vault =
        v.copy(goals = v.goals.filter { it.id != id }, tasks = v.tasks.filter { it.goalId != id })

    // ---- tasks ----

    fun addTask(v: Vault, now: Long, goalId: String, title: String, date: String, slot: Slot): Vault {
        if (title.isBlank() || v.goals.none { it.id == goalId }) return v
        val t = Task(goalId = goalId, title = title.trim(), date = date, slot = slot, originalDate = date, createdAt = now, updatedAt = now)
        return v.copy(tasks = v.tasks + t)
    }

    fun removeTask(v: Vault, id: String): Vault = v.copy(tasks = v.tasks.filter { it.id != id })

    fun startTask(v: Vault, now: Long, id: String): Vault =
        log(mapTask(v, id, now) { it.copy(status = TaskStatus.STARTED) }, now, Decision.START, id)

    fun finishTask(v: Vault, now: Long, id: String): Vault =
        log(mapTask(v, id, now) { it.copy(status = TaskStatus.DONE, doneAt = now) }, now, Decision.DONE, id)

    /** "Later": snoozes a task. Allowed only [max] times per task. */
    fun later(v: Vault, now: Long, id: String, minutes: Int, max: Int): Vault {
        val t = v.tasks.firstOrNull { it.id == id } ?: return v
        if (t.laterCount >= max) return v
        val nv = mapTask(v, id, now) { it.copy(snoozeUntil = now + minutes * MIN, laterCount = it.laterCount + 1) }
        return log(nv, now, Decision.LATER, id)
    }

    /** Confirmed move of an overdue task into a free gap. Keeps the original due date for display. */
    fun moveTask(v: Vault, now: Long, id: String, date: String, slot: Slot): Vault {
        val nv = mapTask(v, id, now) {
            it.copy(date = date, slot = slot, status = TaskStatus.PENDING, laterCount = 0, snoozeUntil = 0, rescheduled = true)
        }
        return log(nv, now, Decision.MOVED, id)
    }

    /** Emergency exit: ends the lock early. Noted in the log, and reminders pause for 30 minutes. */
    fun emergencyExit(v: Vault, now: Long): Vault =
        log(v.copy(state = v.state.copy(bypassUntil = now + 30 * MIN)), now, Decision.EMERGENCY)

    fun markShown(v: Vault, now: Long): Vault = v.copy(state = v.state.copy(lastShownAt = now))

    // ---- building plans ----

    /** Same task, every day from [from], [count] days (never past the goal's last day). Returns the new vault and how many were added. */
    fun repeatRoutine(v: Vault, now: Long, goalId: String, title: String, slot: Slot, from: LocalDate, count: Int): Pair<Vault, Int> {
        val goal = v.goals.firstOrNull { it.id == goalId } ?: return v to 0
        if (title.isBlank()) return v to 0
        val end = Planner.goalEnd(goal)
        var x = v
        var added = 0
        for (i in 0 until count) {
            val d = from.plusDays(i.toLong())
            if (d.isAfter(end)) break
            x = addTask(x, now, goalId, title, d.toString(), slot)
            added++
        }
        return x to added
    }

    /** Splits a goal into steps: one line = one task, [perDay] tasks a day (1 = morning, 2 = morning + evening, 3 = all three). */
    fun splitSteps(v: Vault, now: Long, goalId: String, steps: List<String>, from: LocalDate, perDay: Int): Pair<Vault, Int> {
        val goal = v.goals.firstOrNull { it.id == goalId } ?: return v to 0
        val slots = when (perDay) {
            1 -> listOf(Slot.MORNING)
            2 -> listOf(Slot.MORNING, Slot.EVENING)
            else -> Slots.PLANNABLE
        }
        val end = Planner.goalEnd(goal)
        var x = v
        var added = 0
        var i = 0
        for (step in steps.map { it.trim() }.filter { it.isNotEmpty() }) {
            val d = from.plusDays((i / slots.size).toLong())
            if (d.isAfter(end)) break
            x = addTask(x, now, goalId, step, d.toString(), slots[i % slots.size])
            added++
            i++
        }
        return x to added
    }

    fun fromOnboarding(d: OnboardingData, now: Long, today: LocalDate): Vault {
        val v = Vault.empty(now).copy(settings = d.settings)
        return addGoal(v, now, d.goalTitle, d.why, today.toString(), d.days)
    }
}
