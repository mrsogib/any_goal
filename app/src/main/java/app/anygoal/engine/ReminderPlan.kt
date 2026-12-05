package app.anygoal.engine

import app.anygoal.model.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Decides when to remind. Works on the schedule-only copy (no task text). */
object ReminderPlan {
    fun isQuiet(s: UserSettings, now: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        if (!s.quietEnabled) return false
        val m = Planner.minuteOf(now, zone)
        val a = s.quietStartMin
        val b = s.quietEndMin
        return when {
            a == b -> false
            a < b -> m in a until b
            else -> m >= a || m < b
        }
    }

    fun dueNow(m: Mirror, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<MirrorTask> {
        val today = Planner.dateOf(now, zone).toString()
        val mins = Planner.minuteOf(now, zone)
        return m.tasks.filter {
            !it.started && it.date == today && Slots.minute(m.settings, it.slot) <= mins && it.snoozeUntil <= now
        }
    }

    fun shouldPrompt(m: Mirror, now: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        if (dueNow(m, now, zone).isEmpty()) return false
        if (isQuiet(m.settings, now, zone)) return false
        if (m.state.bypassUntil > now) return false
        val last = maxOf(m.state.lastShownAt, m.lastReminderAt)
        return now - last >= m.settings.repeatMinutes * 60_000L
    }

    /** The next moment worth waking up for. */
    fun next(m: Mirror, now: Long, zone: ZoneId = ZoneId.systemDefault()): Long? {
        val s = m.settings
        val c = mutableListOf<Long>()
        for (t in m.tasks) {
            if (t.started) continue
            val at = LocalDate.parse(t.date).atStartOfDay(zone).plusMinutes(Slots.minute(s, t.slot).toLong()).toInstant().toEpochMilli()
            val whenDue = maxOf(at, t.snoozeUntil)
            if (whenDue > now) c.add(whenDue)
        }
        if (dueNow(m, now, zone).isNotEmpty()) {
            val last = maxOf(m.state.lastShownAt, m.lastReminderAt)
            c.add(maxOf(last + s.repeatMinutes * 60_000L, now + 60_000L, m.state.bypassUntil))
        }
        return c.minOrNull()
    }
}
