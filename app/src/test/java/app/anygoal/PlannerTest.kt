package app.anygoal

import app.anygoal.engine.*
import app.anygoal.model.*
import org.junit.Assert.*
import org.junit.Test

class PlannerTest {
    @Test fun dueNow_onlyTasksWhoseTimeHasCome() {
        val due = Planner.dueNow(fullVault(), NOW, UTC)
        assertEquals(listOf("Read chapter 1"), due.map { it.title })
        val later = Planner.dueNow(fullVault(), at(2026, 12, 5, 15, 0), UTC)
        assertEquals(listOf("Read chapter 1", "Solve 10 problems"), later.map { it.title })
    }

    @Test fun dueNow_skipsSnoozed_butKeepsStarted() {
        var v = fullVault()
        v = Decisions.later(v, NOW, v.taskByTitle("Read chapter 1").id, 30, 2)
        assertTrue(Planner.dueNow(v, NOW + 1, UTC).isEmpty())
        assertEquals(1, Planner.dueNow(v, NOW + 31 * 60_000L, UTC).size)
        // a started task counts as due even before its time of day
        val started = fullVault().let { Decisions.startTask(it, NOW, it.taskByTitle("Review notes").id) }
        assertTrue(Planner.dueNow(started, NOW, UTC).any { it.title == "Review notes" })
    }

    @Test fun overdue_isOpenTasksFromEarlierDays() {
        var v = fullVault()
        val g = v.goals[0].id
        v = Decisions.addTask(v, NOW, g, "Old open", "2026-12-03", Slot.MORNING)
        v = Decisions.addTask(v, NOW, g, "Old done", "2026-12-02", Slot.MORNING)
        v = Decisions.finishTask(v, NOW, v.taskByTitle("Old done").id)
        assertEquals(listOf("Old open"), Planner.overdue(v, NOW, UTC).map { it.title })
    }

    @Test fun proposals_useFreeGaps_andNeverOccupiedSlots() {
        var v = fullVault()
        val g = v.goals[0].id
        v = Decisions.addTask(v, NOW, g, "Missed A", "2026-12-03", Slot.MORNING)
        v = Decisions.addTask(v, NOW, g, "Missed B", "2026-12-04", Slot.MORNING)
        val p = Planner.proposals(v, NOW, UTC)
        assertEquals(2, p.size)
        // at 12:00 today: morning and midday are past, afternoon and evening are taken -> late afternoon, then night
        assertEquals(TODAY to Slot.LATE_AFTERNOON, p[0].date to p[0].slot)
        assertEquals(TODAY to Slot.NIGHT, p[1].date to p[1].slot)
        assertEquals(p.map { it.date to it.slot }.toSet().size, p.size)
    }

    @Test fun proposals_moveToNextDay_whenTodayIsFull() {
        var v = fullVault()
        val g = v.goals[0].id
        // fill the remaining free slots today
        v = Decisions.addTask(v, NOW, g, "x1", TODAY, Slot.LATE_AFTERNOON)
        v = Decisions.addTask(v, NOW, g, "x2", TODAY, Slot.NIGHT)
        v = Decisions.addTask(v, NOW, g, "Missed", "2026-12-03", Slot.MORNING)
        val p = Planner.proposals(v, NOW, UTC).single()
        assertEquals("2026-12-06", p.date)
        assertEquals(Slot.MORNING, p.slot)
    }

    @Test fun proposals_stopAtThePlanEnd() {
        var v = Decisions.fromOnboarding(OnboardingData("Short goal", "", 3, UserSettings()), NOW, java.time.LocalDate.of(2026, 12, 1))
        v = Decisions.addTask(v, NOW, v.goals[0].id, "Missed", "2026-12-02", Slot.MORNING)
        // the plan ended on 3 Dec, so there is no gap to suggest
        assertTrue(Planner.proposals(v, NOW, UTC).isEmpty())
    }

    @Test fun dayState_andProgress() {
        var v = fullVault()
        assertEquals(DayState.OPEN, Planner.dayState(v, TODAY, TODAY))
        assertEquals(DayState.NONE, Planner.dayState(v, "2026-12-20", TODAY))
        assertEquals(DayState.OVERDUE, Planner.dayState(v, TODAY, "2026-12-06"))
        v.tasks.forEach { v = Decisions.finishTask(v, NOW, it.id) }
        assertEquals(DayState.ALL_DONE, Planner.dayState(v, TODAY, TODAY))
        assertEquals(3 to 3, Planner.progress(v, v.goals[0].id))
    }

    @Test fun slotTimes_followSettings() {
        val s = UserSettings()
        assertEquals(8 * 60, Slots.minute(s, Slot.MORNING))
        assertEquals(11 * 60, Slots.minute(s, Slot.MIDDAY))
        assertEquals(16 * 60 + 30, Slots.minute(s, Slot.LATE_AFTERNOON))
        assertEquals(21 * 60 + 30, Slots.minute(s, Slot.NIGHT))
    }
}
