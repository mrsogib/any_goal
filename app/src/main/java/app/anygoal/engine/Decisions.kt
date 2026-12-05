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

    // ---- goals (ranked) ----

    /** Gives active goals the ranks 0, 1, 2... in the given order. Finished goals are left alone. */
    private fun renumber(goals: List<Goal>, order: List<String>): List<Goal> {
        val pos = order.withIndex().associate { it.value to it.index }
        return goals.map { g -> if (g.finishedAt == null) g.copy(rank = pos[g.id] ?: g.rank) else g }
    }

    /** Adds a goal. [position] is where it sits in the priority list (0 = top). Default: last. */
    fun addGoal(v: Vault, now: Long, title: String, why: String, startDate: String, days: Int, position: Int? = null): Vault {
        if (title.isBlank()) return v
        val g = Goal(title = title.trim(), why = why.trim(), startDate = startDate, days = days.coerceIn(1, MAX_PLAN_DAYS), createdAt = now, updatedAt = now)
        val order = v.activeGoals().map { it.id }.toMutableList()
        order.add((position ?: order.size).coerceIn(0, order.size), g.id)
        return v.copy(goals = renumber(v.goals + g, order))
    }

    fun moveGoal(v: Vault, id: String, newIndex: Int): Vault {
        val order = v.activeGoals().map { it.id }.toMutableList()
        if (id !in order) return v
        order.remove(id)
        order.add(newIndex.coerceIn(0, order.size), id)
        return v.copy(goals = renumber(v.goals, order))
    }

    /** Finishing keeps the goal and its tasks as an achievement. It leaves the priority list and the others move up. */
    fun finishGoal(v: Vault, now: Long, id: String): Vault {
        if (v.goals.none { it.id == id && it.finishedAt == null }) return v
        val goals = v.goals.map { if (it.id == id) it.copy(finishedAt = now, updatedAt = now) else it }
        return v.copy(goals = renumber(goals, v.activeGoals().map { it.id }.filter { it != id }))
    }

    /** Brings an achievement back as an active goal, at the bottom of the priorities. */
    fun reopenGoal(v: Vault, now: Long, id: String): Vault {
        if (v.goals.none { it.id == id && it.finishedAt != null }) return v
        val goals = v.goals.map { if (it.id == id) it.copy(finishedAt = null, updatedAt = now) else it }
        return v.copy(goals = renumber(goals, v.activeGoals().map { it.id } + id))
    }

    fun updateGoal(v: Vault, now: Long, id: String, title: String, why: String, days: Int): Vault {
        if (title.isBlank()) return v
        return v.copy(
            goals = v.goals.map {
                if (it.id == id) it.copy(title = title.trim(), why = why.trim(), days = days.coerceIn(1, MAX_PLAN_DAYS), updatedAt = now) else it
            },
        )
    }

    fun deleteGoal(v: Vault, id: String): Vault {
        val order = v.activeGoals().map { it.id }.filter { it != id }
        return v.copy(goals = renumber(v.goals.filter { it.id != id }, order), tasks = v.tasks.filter { it.goalId != id })
    }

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
