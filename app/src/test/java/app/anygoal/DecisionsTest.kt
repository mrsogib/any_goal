package app.anygoal

import app.anygoal.engine.Decisions
import app.anygoal.model.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class DecisionsTest {
    @Test fun later_isLimitedToTwoPerTask() {
        var v = fullVault()
        val id = v.taskByTitle("Read chapter 1").id
        v = Decisions.later(v, NOW, id, 30, 2)
        v = Decisions.later(v, NOW + 1, id, 30, 2)
        val third = Decisions.later(v, NOW + 2, id, 30, 2)
        assertEquals(2, third.taskByTitle("Read chapter 1").laterCount)
        assertEquals(v, third)
    }

    @Test fun startAndFinish_changeStatusAndLog() {
        var v = fullVault()
        val id = v.taskByTitle("Read chapter 1").id
        v = Decisions.startTask(v, NOW, id)
        assertEquals(TaskStatus.STARTED, v.taskByTitle("Read chapter 1").status)
        v = Decisions.finishTask(v, NOW + 5, id)
        assertEquals(TaskStatus.DONE, v.taskByTitle("Read chapter 1").status)
        assertEquals(listOf(Decision.START, Decision.DONE), v.checkIns.map { it.decision })
    }

    @Test fun moveTask_keepsOriginalDueDate_andMarksRescheduled() {
        var v = fullVault()
        v = Decisions.addTask(v, NOW, v.goals[0].id, "Missed", "2026-12-03", Slot.MORNING)
        val id = v.taskByTitle("Missed").id
        v = Decisions.moveTask(v, NOW, id, "2026-12-07", Slot.MIDDAY)
        val t = v.taskByTitle("Missed")
        assertEquals("2026-12-07", t.date)
        assertEquals("2026-12-03", t.originalDate)
        assertTrue(t.rescheduled)
        assertEquals(TaskStatus.PENDING, t.status)
    }

    @Test fun repeatRoutine_neverPassesTheLastDayOfThePlan() {
        val v = Decisions.fromOnboarding(OnboardingData("G", "", 5, UserSettings()), NOW, LocalDate.of(2026, 12, 1))
        val (nv, added) = Decisions.repeatRoutine(v, NOW, v.goals[0].id, "Walk", Slot.EVENING, LocalDate.of(2026, 12, 3), 30)
        assertEquals(3, added) // 3, 4 and 5 December
        assertEquals(3, nv.tasks.size)
    }

    @Test fun splitSteps_twoPerDay_usesMorningThenEvening() {
        val v = Decisions.fromOnboarding(OnboardingData("G", "", 30, UserSettings()), NOW, LocalDate.of(2026, 12, 1))
        val (nv, added) = Decisions.splitSteps(v, NOW, v.goals[0].id, listOf("a", "b", "c", "", "d"), LocalDate.of(2026, 12, 5), 2)
        assertEquals(4, added)
        assertEquals(listOf("2026-12-05", "2026-12-05", "2026-12-06", "2026-12-06"), nv.tasks.map { it.date })
        assertEquals(listOf(Slot.MORNING, Slot.EVENING, Slot.MORNING, Slot.EVENING), nv.tasks.map { it.slot })
    }

    @Test fun emergencyExit_isLogged_andPausesReminders() {
        val after = Decisions.emergencyExit(fullVault(), NOW)
        assertEquals(Decision.EMERGENCY, after.checkIns.last().decision)
        assertEquals(NOW + 30 * 60_000L, after.state.bypassUntil)
    }

    @Test fun deleteGoal_removesItsTasks() {
        val v = fullVault()
        val r = Decisions.deleteGoal(v, v.goals[0].id)
        assertTrue(r.goals.isEmpty() && r.tasks.isEmpty())
    }

    @Test fun planLength_isCappedAtSixMonths() {
        val v = Decisions.addGoal(Vault.empty(NOW), NOW, "Long", "", "2026-12-01", 999)
        assertEquals(MAX_PLAN_DAYS, v.goals[0].days)
    }

    @Test fun blankTitles_areIgnored() {
        val v = fullVault()
        assertEquals(v, Decisions.addTask(v, NOW, v.goals[0].id, "  ", TODAY, Slot.MORNING))
    }

    // ---- ranked goals and achievements ----

    private fun threeGoals(): Vault {
        var v = Vault.empty(NOW)
        v = Decisions.addGoal(v, NOW, "A", "", "2026-12-01", 30)
        v = Decisions.addGoal(v, NOW + 1, "B", "", "2026-12-01", 30)
        v = Decisions.addGoal(v, NOW + 2, "C", "", "2026-12-01", 30)
        return v
    }

    private fun order(v: Vault) = v.activeGoals().map { it.title }

    @Test fun newGoals_go_last_byDefault() = assertEquals(listOf("A", "B", "C"), order(threeGoals()))

    @Test fun addGoal_atAPosition_shiftsTheOthersDown() {
        val v = Decisions.addGoal(threeGoals(), NOW + 3, "New", "", "2026-12-01", 30, 1)
        assertEquals(listOf("A", "New", "B", "C"), order(v))
        assertEquals(listOf(0, 1, 2, 3), v.activeGoals().map { it.rank })
    }

    @Test fun addGoal_positionIsClamped() {
        assertEquals(listOf("New", "A", "B", "C"), order(Decisions.addGoal(threeGoals(), NOW, "New", "", "2026-12-01", 30, -5)))
        assertEquals(listOf("A", "B", "C", "New"), order(Decisions.addGoal(threeGoals(), NOW, "New", "", "2026-12-01", 30, 99)))
    }

    @Test fun moveGoal_reorders() {
        val v = threeGoals()
        val c = v.goals.first { it.title == "C" }.id
        assertEquals(listOf("C", "A", "B"), order(Decisions.moveGoal(v, c, 0)))
    }

    @Test fun finishGoal_keepsItAsAchievement_andOthersMoveUp() {
        var v = threeGoals()
        val g = v.goals.first { it.title == "A" }.id
        v = Decisions.addTask(v, NOW, g, "Keep me", TODAY, Slot.MORNING)
        v = Decisions.finishGoal(v, NOW + 10, g)
        assertEquals(listOf("B", "C"), order(v))
        assertEquals(listOf(0, 1), v.activeGoals().map { it.rank }) // no gap in the priority numbers
        assertEquals(listOf("A"), v.finishedGoals().map { it.title })
        assertEquals(1, v.tasks.size) // nothing is deleted
        assertEquals(3, v.goals.size)
    }

    @Test fun reopenGoal_returnsToTheBottom() {
        var v = threeGoals()
        val a = v.goals.first { it.title == "A" }.id
        v = Decisions.finishGoal(v, NOW, a)
        v = Decisions.reopenGoal(v, NOW + 1, a)
        assertEquals(listOf("B", "C", "A"), order(v))
        assertTrue(v.finishedGoals().isEmpty())
    }

    @Test fun deleteGoal_closesTheGapInPriorities() {
        var v = threeGoals()
        v = Decisions.deleteGoal(v, v.goals.first { it.title == "B" }.id)
        assertEquals(listOf("A", "C"), order(v))
        assertEquals(listOf(0, 1), v.activeGoals().map { it.rank })
    }
}
