package app.anygoal

import app.anygoal.engine.Decisions
import app.anygoal.model.*
import org.junit.Assert.*
import org.junit.Test

class DecisionsTest {
    @Test fun onboarding_buildsFullPlan() {
        val v = fullVault()
        assertEquals("Build a UX portfolio", v.objective?.title)
        assertEquals("Case study 1", v.currentMilestone()?.title)
        assertEquals("Finish research", v.currentOutcome()?.title)
        assertEquals("Write three findings", v.currentAction()?.title)
    }

    @Test fun complete_marksDoneAndLogs() {
        val v = Decisions.complete(fullVault(), NOW + 5)
        assertNull(v.currentAction())
        assertEquals(Decision.DONE, v.checkIns.last().decision)
    }

    @Test fun schedule_and_notToday_countAsPostponements() {
        var v = Decisions.schedule(fullVault(), NOW, NOW + 1000)
        v = Decisions.notToday(v, NOW)
        assertEquals(2, v.currentAction()?.postponeCount)
    }

    @Test fun rewrite_resetsPostponements() {
        var v = Decisions.notToday(fullVault(), NOW)
        v = Decisions.rewrite(v, NOW, "Open the notes", 5)
        assertEquals(0, v.currentAction()?.postponeCount)
        assertEquals(5, v.currentAction()?.minutes)
    }

    @Test fun emergencyExit_isLoggedWithoutJudgment_andQuietsPrompts() {
        val before = fullVault()
        val after = Decisions.emergencyExit(before, NOW)
        assertEquals(Decision.EMERGENCY, after.checkIns.last().decision)
        assertTrue(after.state.bypassUntil > NOW)
    }

    @Test fun syncPlan_editsInPlace_andReplacesAction() {
        val v = fullVault()
        val r = Decisions.syncPlan(v, NOW + 1, "New objective", "why", null, "Case study 2", "Draft outline", "Open notes", 10)
        assertEquals("New objective", r.objective?.title)
        assertEquals(1, r.milestones.size)
        assertEquals("Case study 2", r.currentMilestone()?.title)
        assertEquals("Draft outline", r.currentOutcome()?.title)
        assertEquals("Open notes", r.currentAction()?.title)
        assertEquals(10, r.currentAction()?.minutes)
        assertEquals(1, r.actions.count { it.status == ActionStatus.DROPPED })
    }

    @Test fun syncPlan_withSameValues_changesNothingImportant() {
        val v = fullVault()
        val r = Decisions.syncPlan(v, NOW + 1, "Build a UX portfolio", "Meaningful work", "2027-06-01", "Case study 1", "Finish research", "Write three findings", 15)
        assertEquals(v.actions.size, r.actions.size)
        assertEquals(v.milestones, r.milestones)
    }

    @Test fun removeMilestone_removesChildren() {
        val v = fullVault()
        val r = Decisions.removeMilestone(v, v.currentMilestone()!!.id)
        assertTrue(r.milestones.isEmpty() && r.outcomes.isEmpty() && r.actions.none { it.status == ActionStatus.ACTIVE })
    }
}
