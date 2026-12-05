package app.anygoal.engine

import app.anygoal.model.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

object Slots {
    val ALL: List<Slot> = Slot.values().toList()
    val PLANNABLE = listOf(Slot.MORNING, Slot.AFTERNOON, Slot.EVENING)

    fun minute(s: UserSettings, slot: Slot): Int = when (slot) {
        Slot.MORNING -> s.morningMin
        Slot.MIDDAY -> (s.morningMin + s.afternoonMin) / 2
        Slot.AFTERNOON -> s.afternoonMin
        Slot.LATE_AFTERNOON -> (s.afternoonMin + s.eveningMin) / 2
        Slot.EVENING -> s.eveningMin
        Slot.NIGHT -> minOf(s.eveningMin + 150, 23 * 60 + 30)
    }

    fun label(slot: Slot): String = when (slot) {
        Slot.MORNING -> "Morning"
        Slot.MIDDAY -> "Midday"
        Slot.AFTERNOON -> "Afternoon"
        Slot.LATE_AFTERNOON -> "Late afternoon"
        Slot.EVENING -> "Evening"
        Slot.NIGHT -> "Night"
    }
}

data class Proposal(val taskId: String, val date: String, val slot: Slot)

enum class DayState { NONE, ALL_DONE, OPEN, OVERDUE }

/**
 * Pure planning rules: what is due, what is overdue, and where overdue tasks could go.
 * Only tasks of active (unfinished) goals count. Within the same time of day, higher-priority goals come first.
 */
object Planner {
    fun dateOf(now: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()

    fun minuteOf(now: Long, zone: ZoneId = ZoneId.systemDefault()): Int {
        val t = Instant.ofEpochMilli(now).atZone(zone)
        return t.hour * 60 + t.minute
    }

    fun goalEnd(g: Goal): LocalDate = LocalDate.parse(g.startDate).plusDays((g.days - 1).toLong())

    private fun ranks(v: Vault): Map<String, Int> = v.activeGoals().withIndex().associate { it.value.id to it.index }

    /** Tasks that still belong to an unfinished goal. */
    fun liveTasks(v: Vault): List<Task> {
        val r = ranks(v)
        return v.tasks.filter { it.goalId in r }
    }

    private fun ordered(v: Vault, list: List<Task>): List<Task> {
        val r = ranks(v)
        return list.sortedWith(
            compareBy({ Slots.minute(v.settings, it.slot) }, { r[it.goalId] ?: Int.MAX_VALUE }, { it.createdAt }),
        )
    }

    /** Tasks whose time of day has arrived today, not done, not snoozed. Started tasks always count. */
    fun dueNow(v: Vault, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<Task> {
        val today = dateOf(now, zone).toString()
        val m = minuteOf(now, zone)
        return ordered(
            v,
            liveTasks(v).filter {
                it.status != TaskStatus.DONE && it.date == today &&
                    (it.status == TaskStatus.STARTED || (Slots.minute(v.settings, it.slot) <= m && it.snoozeUntil <= now))
            },
        )
    }

    fun remainingToday(v: Vault, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<Task> {
        val today = dateOf(now, zone).toString()
        return ordered(v, liveTasks(v).filter { it.status != TaskStatus.DONE && it.date == today })
    }

    fun tasksOn(v: Vault, date: String): List<Task> = ordered(v, liveTasks(v).filter { it.date == date })

    fun overdue(v: Vault, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<Task> {
        val today = dateOf(now, zone).toString()
        return liveTasks(v).filter { it.status != TaskStatus.DONE && it.date < today }
            .sortedWith(compareBy({ it.originalDate }, { it.date }, { it.createdAt }))
    }

    /** (done, total) for one goal. */
    fun progress(v: Vault, goalId: String): Pair<Int, Int> {
        val t = v.tasks.filter { it.goalId == goalId }
        return t.count { it.status == TaskStatus.DONE } to t.size
    }

    fun dayState(v: Vault, date: String, today: String): DayState {
        val t = liveTasks(v).filter { it.date == date }
        if (t.isEmpty()) return DayState.NONE
        if (t.all { it.status == TaskStatus.DONE }) return DayState.ALL_DONE
        return if (date < today) DayState.OVERDUE else DayState.OPEN
    }

    /**
     * Suggests a free gap for every overdue task: any time of day (dedicated or in-between) with no task,
     * on any day until that goal's plan ends. Higher-priority goals get the earliest gaps; within a goal, the oldest first.
     * Nothing moves until you confirm.
     */
    fun proposals(v: Vault, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<Proposal> {
        val today = dateOf(now, zone)
        val nowMin = minuteOf(now, zone)
        val todayStr = today.toString()
        val r = ranks(v)
        val occupied = liveTasks(v).filter { it.date >= todayStr }.map { it.date to it.slot }.toMutableSet()
        val out = mutableListOf<Proposal>()
        val queue = overdue(v, now, zone).sortedWith(compareBy({ r[it.goalId] ?: Int.MAX_VALUE }, { it.originalDate }, { it.date }))
        for (t in queue) {
            val goal = v.goals.firstOrNull { it.id == t.goalId } ?: continue
            val end = goalEnd(goal)
            var d = today
            var placed = false
            while (!placed && !d.isAfter(end)) {
                for (slot in Slots.ALL) {
                    if (d == today && Slots.minute(v.settings, slot) <= nowMin) continue
                    val key = d.toString() to slot
                    if (key !in occupied) {
                        occupied.add(key)
                        out.add(Proposal(t.id, d.toString(), slot))
                        placed = true
                        break
                    }
                }
                d = d.plusDays(1)
            }
        }
        return out
    }
}
