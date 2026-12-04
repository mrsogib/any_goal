package app.anygoal.engine

import app.anygoal.model.*
import java.time.Instant
import java.time.ZoneId

/** Pure functions: (vault, time, choice) -> new vault. Easy to test, no Android needed. */
object Decisions {
    const val MIN = 60_000L
    const val HOUR = 3_600_000L

    fun log(v: Vault, now: Long, d: Decision, note: String? = null, actionId: String? = v.currentAction()?.id): Vault {
        val events = v.promptEvents.toMutableList()
        val last = events.lastOrNull()
        if (last != null && last.decision == null) events[events.lastIndex] = last.copy(decision = d)
        val clean = note?.trim()?.takeIf { it.isNotEmpty() }
        return v.copy(
            checkIns = v.checkIns + CheckIn(at = now, decision = d, actionId = actionId, note = clean),
            promptEvents = events,
        )
    }

    fun recordPrompt(v: Vault, p: Prompt, now: Long, trigger: String): Vault =
        v.copy(promptEvents = v.promptEvents + PromptEvent(at = now, type = p.type, trigger = trigger))

    fun markShown(v: Vault, now: Long, reason: ShowReason?, zone: ZoneId = ZoneId.systemDefault()): Vault {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toString()
        val st = v.state.copy(
            lastShownAt = now,
            lastFirstOpenDate = today,
            lastEveningDate = if (reason == ShowReason.EVENING_REVIEW) today else v.state.lastEveningDate,
        )
        return v.copy(state = st)
    }

    private fun updateCurrent(v: Vault, now: Long, f: (NextAction) -> NextAction): Vault {
        val id = v.currentAction()?.id ?: return v
        return v.copy(actions = v.actions.map { if (it.id == id) f(it).copy(updatedAt = now) else it })
    }

    fun complete(v: Vault, now: Long): Vault {
        val a = v.currentAction() ?: return v
        val nv = updateCurrent(v, now) { it.copy(status = ActionStatus.DONE, completedAt = now) }
        return log(nv, now, Decision.DONE, null, a.id)
    }

    fun start(v: Vault, now: Long) = log(v, now, Decision.START)

    fun rewrite(v: Vault, now: Long, title: String, minutes: Int): Vault {
        if (title.isBlank() || v.currentAction() == null) return v
        val nv = updateCurrent(v, now) { it.copy(title = title.trim(), minutes = minutes, postponeCount = 0, scheduledFor = null) }
        return log(nv, now, Decision.SMALLER)
    }

    fun schedule(v: Vault, now: Long, at: Long): Vault {
        val nv = updateCurrent(v, now) { it.copy(scheduledFor = at, postponeCount = it.postponeCount + 1) }
        return log(nv, now, Decision.SCHEDULE)
    }

    fun notToday(v: Vault, now: Long): Vault {
        val nv = updateCurrent(v, now) { it.copy(postponeCount = it.postponeCount + 1) }
        return log(nv, now, Decision.NOT_TODAY)
    }

    fun rest(v: Vault, now: Long): Vault =
        log(v.copy(state = v.state.copy(restUntil = now + v.settings.restCooldownHours * HOUR)), now, Decision.REST)

    fun endRest(v: Vault): Vault = v.copy(state = v.state.copy(restUntil = 0))

    fun dismiss(v: Vault, now: Long): Vault =
        log(v.copy(state = v.state.copy(bypassUntil = now + v.settings.bypassCooldownMinutes * MIN)), now, Decision.DISMISS)

    /** Emergency exit: ends the session early. It is recorded in History without judgment. */
    fun emergencyExit(v: Vault, now: Long): Vault =
        log(v.copy(state = v.state.copy(bypassUntil = now + v.settings.bypassCooldownMinutes * MIN)), now, Decision.EMERGENCY)

    fun note(v: Vault, now: Long, text: String): Vault = if (text.isBlank()) v else log(v, now, Decision.NOTE, text)

    fun pause(v: Vault, now: Long): Vault =
        log(v.copy(objective = v.objective?.copy(paused = true, updatedAt = now)), now, Decision.PAUSE)

    fun resume(v: Vault, now: Long): Vault =
        log(v.copy(objective = v.objective?.copy(paused = false, updatedAt = now)), now, Decision.RESUME)

    fun dropAction(v: Vault, now: Long): Vault {
        val a = v.currentAction() ?: return v
        val nv = updateCurrent(v, now) { it.copy(status = ActionStatus.DROPPED) }
        return log(nv, now, Decision.STOP, null, a.id)
    }

    fun setObjective(v: Vault, now: Long, title: String, why: String, date: String?): Vault {
        if (title.isBlank()) return v
        val d = date?.trim()?.takeIf { it.isNotEmpty() }
        val o = v.objective
        val no = if (o == null) Objective(title = title.trim(), why = why.trim(), targetDate = d, createdAt = now, updatedAt = now)
        else o.copy(title = title.trim(), why = why.trim(), targetDate = d, updatedAt = now)
        return v.copy(objective = no)
    }

    fun addMilestone(v: Vault, now: Long, title: String): Vault {
        if (title.isBlank()) return v
        return v.copy(milestones = v.milestones + Milestone(title = title.trim(), createdAt = now, updatedAt = now))
    }

    fun addOutcome(v: Vault, now: Long, title: String): Vault {
        val m = v.currentMilestone() ?: return v
        if (title.isBlank()) return v
        return v.copy(outcomes = v.outcomes + WeeklyOutcome(milestoneId = m.id, title = title.trim(), createdAt = now, updatedAt = now))
    }

    /** Sets the next action. Any existing active action for this outcome is dropped (this also works as "edit"). */
    fun setAction(v: Vault, now: Long, title: String, minutes: Int): Vault {
        val o = v.currentOutcome() ?: return v
        if (title.isBlank()) return v
        val old = v.currentAction()
        val dropped = v.actions.map { if (it.id == old?.id) it.copy(status = ActionStatus.DROPPED, updatedAt = now) else it }
        val na = NextAction(outcomeId = o.id, title = title.trim(), minutes = minutes, createdAt = now, updatedAt = now)
        return log(v.copy(actions = dropped + na), now, Decision.PLAN, null, na.id)
    }

    fun finishMilestone(v: Vault, now: Long, id: String): Vault =
        v.copy(milestones = v.milestones.map { if (it.id == id) it.copy(done = true, updatedAt = now) else it })

    fun finishOutcome(v: Vault, now: Long, id: String): Vault =
        v.copy(outcomes = v.outcomes.map { if (it.id == id) it.copy(done = true, updatedAt = now) else it })

    fun removeMilestone(v: Vault, id: String): Vault {
        val oids = v.outcomes.filter { it.milestoneId == id }.map { it.id }.toSet()
        return v.copy(
            milestones = v.milestones.filter { it.id != id },
            outcomes = v.outcomes.filter { it.milestoneId != id },
            actions = v.actions.filter { it.outcomeId !in oids },
        )
    }

    fun removeOutcome(v: Vault, id: String): Vault =
        v.copy(outcomes = v.outcomes.filter { it.id != id }, actions = v.actions.filter { it.outcomeId != id })

    fun renameMilestone(v: Vault, now: Long, title: String): Vault {
        val m = v.currentMilestone() ?: return addMilestone(v, now, title)
        if (title.isBlank() || m.title == title.trim()) return v
        return v.copy(milestones = v.milestones.map { if (it.id == m.id) it.copy(title = title.trim(), updatedAt = now) else it })
    }

    fun renameOutcome(v: Vault, now: Long, title: String): Vault {
        val o = v.currentOutcome() ?: return addOutcome(v, now, title)
        if (title.isBlank() || o.title == title.trim()) return v
        return v.copy(outcomes = v.outcomes.map { if (it.id == o.id) it.copy(title = title.trim(), updatedAt = now) else it })
    }

    /** One call for the simple Plan screen: edit objective, milestone, outcome and next action together. */
    fun syncPlan(
        v: Vault, now: Long, objective: String, why: String, date: String?,
        milestone: String, outcome: String, action: String, minutes: Int,
    ): Vault {
        var x = setObjective(v, now, objective, why, date)
        if (milestone.isNotBlank()) x = renameMilestone(x, now, milestone)
        if (outcome.isNotBlank()) x = renameOutcome(x, now, outcome)
        if (action.isNotBlank()) {
            val a = x.currentAction()
            if (a == null || a.title != action.trim() || a.minutes != minutes) x = setAction(x, now, action, minutes)
        }
        return x
    }

    fun fromOnboarding(d: OnboardingData, now: Long): Vault {
        var v = Vault.empty(now).copy(settings = d.settings)
        v = setObjective(v, now, d.objective, d.why, d.targetDate)
        v = addMilestone(v, now, d.milestone)
        v = addOutcome(v, now, d.outcome)
        v = setAction(v, now, d.action, d.minutes)
        return v
    }
}
