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

    @Test fun emergencyBypass_isNotLogged() {
        val before = fullVault()
        val after = Decisions.emergencyBypass(before, NOW)
        assertEquals(before.checkIns.size, after.checkIns.size)
        assertTrue(after.state.bypassUntil > NOW)
    }

    @Test fun removeMilestone_removesChildren() {
        val v = fullVault()
        val r = Decisions.removeMilestone(v, v.currentMilestone()!!.id)
        assertTrue(r.milestones.isEmpty() && r.outcomes.isEmpty() && r.actions.none { it.status == ActionStatus.ACTIVE })
    }
}
