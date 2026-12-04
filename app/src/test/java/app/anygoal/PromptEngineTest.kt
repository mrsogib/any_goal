package app.anygoal

import app.anygoal.engine.*
import app.anygoal.model.*
import org.junit.Assert.assertEquals
import org.junit.Test

class PromptEngineTest {
    private fun type(v: Vault, now: Long = NOW) = PromptEngine.select(v, now).type

    @Test fun noObjective_asksOnboarding() = assertEquals(PromptType.ONBOARDING, type(Vault.empty(NOW)))

    @Test fun objectiveOnly_asksMilestone() {
        val v = Decisions.setObjective(Vault.empty(NOW), NOW, "Goal", "", null)
        assertEquals(PromptType.DEFINE_MILESTONE, type(v))
    }

    @Test fun milestoneOnly_asksOutcome() =
        assertEquals(PromptType.DEFINE_OUTCOME, type(Decisions.fromOnboarding(onboarding(outcome = "", action = ""), NOW)))

    @Test fun outcomeWithoutAction_asksAction() =
        assertEquals(PromptType.DEFINE_ACTION, type(Decisions.fromOnboarding(onboarding(action = ""), NOW)))

    @Test fun postponedThreeTimes_asksIfStuck() {
        var v = fullVault()
        repeat(3) { v = Decisions.notToday(v, NOW) }
        assertEquals(PromptType.STUCK_ACTION, type(v))
    }

    @Test fun overdueSchedule_asksIfStuck() {
        val v = Decisions.schedule(fullVault(), NOW, NOW - 13 * 3_600_000L)
        assertEquals(PromptType.STUCK_ACTION, type(v))
    }

    @Test fun scheduledTimeArrived_asksTimeCheck() {
        val v = Decisions.schedule(fullVault(), NOW, NOW - 3_600_000L)
        assertEquals(PromptType.TIME_CHECK, type(v))
    }

    @Test fun intentionalRest_doesNotInterrupt() {
        val v = Decisions.rest(fullVault(), NOW)
        assertEquals(PromptType.RESTING, type(v))
        val d = ShowPolicy.shouldShow(v.settings, v.state, NOW + 1000, UTC)
        assertEquals(false, d.show)
        assertEquals(ShowReason.RESTING, d.reason)
        // after the cooldown, interruptions are allowed again
        assertEquals(PromptType.RE_ENGAGE, type(v, NOW + 25 * 3_600_000L + 3 * DAY))
    }

    @Test fun completedAction_asksContinue() =
        assertEquals(PromptType.AFTER_COMPLETION, type(Decisions.complete(fullVault(), NOW)))

    @Test fun newActionAfterCompletion_backToNormal() {
        val v = Decisions.setAction(Decisions.complete(fullVault(), NOW), NOW + 10, "Next thing", 10)
        assertEquals(PromptType.SMALLEST_STEP, type(v, NOW + 20))
    }

    @Test fun longSilence_asksSmallestMove() =
        assertEquals(PromptType.RE_ENGAGE, type(fullVault(NOW - 10 * DAY)))

    @Test fun pausedObjective_asksResume() =
        assertEquals(PromptType.OBJECTIVE_PAUSED, type(Decisions.pause(fullVault(), NOW)))

    @Test fun normalState_rotatesQuestions() {
        var v = fullVault()
        val seen = mutableListOf<PromptType>()
        repeat(3) {
            val p = PromptEngine.select(v, NOW)
            seen.add(p.type)
            v = Decisions.recordPrompt(v, p, NOW, "test")
        }
        assertEquals(listOf(PromptType.SMALLEST_STEP, PromptType.TIME_CHECK, PromptType.RISK_CHECK), seen)
    }
}
