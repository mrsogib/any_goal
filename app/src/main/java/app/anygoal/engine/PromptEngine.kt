package app.anygoal.engine

import app.anygoal.model.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class Prompt(val type: PromptType, val question: String)

/**
 * The local rules engine. No AI and no network: it reads the user's own data and picks one question.
 * Rules run top to bottom; the first match wins. To change behaviour, edit or reorder the rules in select().
 */
object PromptEngine {
    const val STUCK_POSTPONES = 3
    const val OVERDUE_MS = 12L * 3_600_000L
    const val STALE_MS = 3L * 24 * 3_600_000L

    fun lastActivity(v: Vault): Long = listOf(
        v.checkIns.maxOfOrNull { it.at } ?: 0L,
        v.actions.maxOfOrNull { it.updatedAt } ?: 0L,
        v.outcomes.maxOfOrNull { it.updatedAt } ?: 0L,
        v.milestones.maxOfOrNull { it.updatedAt } ?: 0L,
        v.objective?.updatedAt ?: 0L,
    ).max()

    fun isStuck(a: NextAction, now: Long): Boolean {
        val due = a.scheduledFor
        return a.postponeCount >= STUCK_POSTPONES || (due != null && now - due > OVERDUE_MS)
    }

    fun select(v: Vault, now: Long): Prompt {
        // 1. No objective yet.
        val obj = v.objective
            ?: return Prompt(PromptType.ONBOARDING, "What long-term objective do you want to keep in view?")
        // 2. Paused objective.
        if (obj.paused) return Prompt(PromptType.OBJECTIVE_PAUSED, "This objective is paused. Would you like to resume it?")
        // 3. Intentional rest: no interruption until the cooldown ends.
        if (v.state.restUntil > now) return Prompt(PromptType.RESTING, "You chose to rest. Take the time you need.")
        // 4. No milestone.
        if (v.currentMilestone() == null) {
            return Prompt(PromptType.DEFINE_MILESTONE, "What is the next milestone that would show real progress?")
        }
        // 5. No weekly outcome.
        val out = v.currentOutcome()
            ?: return Prompt(PromptType.DEFINE_OUTCOME, "What is a realistic outcome for this week?")
        // 6. No next action (or one was just completed).
        val act = v.currentAction()
        if (act == null) {
            val finished = v.actions.any { it.outcomeId == out.id && it.status == ActionStatus.DONE }
            val lastDone = v.checkIns.lastOrNull { it.decision == Decision.DONE }
            val fresh = lastDone != null && v.actions.none { it.createdAt > lastDone.at }
            return if (finished && fresh) {
                Prompt(PromptType.AFTER_COMPLETION, "You made progress. Continue, plan the next step, or intentionally stop?")
            } else {
                Prompt(PromptType.DEFINE_ACTION, "Your weekly outcome has no next action. Define one now.")
            }
        }
        // 7. Overdue or postponed several times.
        if (isStuck(act, now)) {
            return Prompt(
                PromptType.STUCK_ACTION,
                "This action has been postponed several times. Is it too large, unclear, blocked, or no longer important?",
            )
        }
        // 8. A planned time has arrived.
        val due = act.scheduledFor
        if (due != null && due <= now) {
            return Prompt(PromptType.TIME_CHECK, "You planned this for now. Do you have ${act.minutes} minutes for it?")
        }
        // 9. Not touched for a while.
        if (now - lastActivity(v) > STALE_MS) {
            return Prompt(PromptType.RE_ENGAGE, "It has been a while. What is the smallest next move toward \"${obj.title}\"?")
        }
        // 10. Otherwise rotate through three gentle questions.
        return when (Math.floorMod(v.promptEvents.size, 3)) {
            0 -> Prompt(PromptType.SMALLEST_STEP, "What is the smallest visible step toward this week's outcome?")
            1 -> Prompt(PromptType.TIME_CHECK, "Do you have ${act.minutes} minutes for the next action now?")
            else -> Prompt(PromptType.RISK_CHECK, "What would reduce risk for this goal today?")
        }
    }
}

enum class ShowReason {
    SKIPPED_TODAY, QUIET_HOURS, RESTING, BYPASS_COOLDOWN, MANUAL_ONLY,
    FIRST_OPEN_TODAY, EVERY_N_HOURS, BEFORE_FOCUS, EVENING_REVIEW, NO_TRIGGER,
}

data class ShowDecision(val show: Boolean, val reason: ShowReason)

/** Decides whether the Intent Screen should appear automatically when the Home screen is shown. */
object ShowPolicy {
    fun minuteOfDay(now: Long, zone: ZoneId): Int {
        val t = Instant.ofEpochMilli(now).atZone(zone)
        return t.hour * 60 + t.minute
    }

    fun isQuiet(s: UserSettings, now: Long, zone: ZoneId): Boolean {
        if (!s.quietEnabled) return false
        val m = minuteOfDay(now, zone)
        val a = s.quietStartMin
        val b = s.quietEndMin
        return when {
            a == b -> false
            a < b -> m in a until b
            else -> m >= a || m < b
        }
    }

    fun shouldShow(s: UserSettings, st: ShowState, now: Long, zone: ZoneId = ZoneId.systemDefault()): ShowDecision {
        if (st.skipUntil > now) return ShowDecision(false, ShowReason.SKIPPED_TODAY)
        if (isQuiet(s, now, zone)) return ShowDecision(false, ShowReason.QUIET_HOURS)
        if (st.restUntil > now) return ShowDecision(false, ShowReason.RESTING)
        if (st.bypassUntil > now) return ShowDecision(false, ShowReason.BYPASS_COOLDOWN)
        if (s.manualOnly) return ShowDecision(false, ShowReason.MANUAL_ONLY)

        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val mins = minuteOfDay(now, zone)

        if (s.triggerFirstOpen && st.lastFirstOpenDate != today.toString()) {
            return ShowDecision(true, ShowReason.FIRST_OPEN_TODAY)
        }
        if (s.triggerEveryN && (st.lastShownAt == 0L || now - st.lastShownAt >= s.everyNHours * 3_600_000L)) {
            return ShowDecision(true, ShowReason.EVERY_N_HOURS)
        }
        if (s.triggerFocus) {
            val start = (s.focusMinutes - 30).coerceAtLeast(0)
            if (mins in start until s.focusMinutes) {
                val windowStart = today.atStartOfDay(zone).plusMinutes(start.toLong()).toInstant().toEpochMilli()
                if (st.lastShownAt < windowStart) return ShowDecision(true, ShowReason.BEFORE_FOCUS)
            }
        }
        if (s.triggerEvening && mins >= s.eveningMinutes && st.lastEveningDate != today.toString()) {
            return ShowDecision(true, ShowReason.EVENING_REVIEW)
        }
        return ShowDecision(false, ShowReason.NO_TRIGGER)
    }
}

object ScheduleOptions {
    fun list(now: Long, zone: ZoneId = ZoneId.systemDefault()): List<Pair<String, Long>> {
        val out = mutableListOf("In one hour" to now + 3_600_000L)
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val evening = today.atStartOfDay(zone).plusHours(18).toInstant().toEpochMilli()
        if (evening > now + 3_600_000L) out.add("This evening" to evening)
        out.add("Tomorrow morning" to today.plusDays(1).atStartOfDay(zone).plusHours(9).toInstant().toEpochMilli())
        return out
    }
}

/** When to post the next gentle notification (used when Any Goal is not the Home app, or in addition to it). */
object ReminderPlan {
    const val MORNING_MIN = 9 * 60

    fun next(m: Mirror, now: Long, zone: ZoneId = ZoneId.systemDefault()): Long? {
        val s = m.settings
        if (m.paused || s.manualOnly) return null
        val today: LocalDate = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        fun at(d: LocalDate, min: Int) = d.atStartOfDay(zone).plusMinutes(min.toLong()).toInstant().toEpochMilli()
        fun occ(min: Int): Long {
            val t = at(today, min)
            return if (t <= now) at(today.plusDays(1), min) else t
        }
        val c = mutableListOf<Long>()
        if (s.triggerFirstOpen) {
            val t = at(today, MORNING_MIN)
            c.add(
                when {
                    t <= now -> at(today.plusDays(1), MORNING_MIN)
                    m.state.lastFirstOpenDate == today.toString() -> at(today.plusDays(1), MORNING_MIN)
                    else -> t
                },
            )
        }
        if (s.triggerEveryN) {
            val base = maxOf(m.state.lastShownAt, m.lastReminderAt)
            c.add(maxOf(base + s.everyNHours * 3_600_000L, now + 15 * 60_000L))
        }
        if (s.triggerFocus) c.add(occ((s.focusMinutes - 30).coerceAtLeast(0)))
        if (s.triggerEvening) c.add(occ(s.eveningMinutes))
        m.scheduledAt?.takeIf { it > now }?.let { c.add(it) }
        return c.minOrNull()
    }

    fun mayNotify(m: Mirror, now: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val s = m.settings
        val st = m.state
        if (m.paused || s.manualOnly) return false
        if (st.skipUntil > now || st.restUntil > now) return false
        if (ShowPolicy.isQuiet(s, now, zone)) return false
        return now - maxOf(st.lastShownAt, m.lastReminderAt) > 30 * 60_000L
    }
}
