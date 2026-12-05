package app.anygoal

import app.anygoal.engine.*
import app.anygoal.model.*
import org.junit.Assert.*
import org.junit.Test

class ReminderPlanTest {
    private fun mirror(settings: UserSettings = UserSettings(), state: ShowState = ShowState(), tasks: List<MirrorTask> = emptyList()) =
        Mirror(settings, state, tasks, 0)

    private val morning = MirrorTask("a", TODAY, Slot.MORNING)

    @Test fun prompts_whenATaskIsDue_andNothingWasShownRecently() =
        assertTrue(ReminderPlan.shouldPrompt(mirror(tasks = listOf(morning)), NOW, UTC))

    @Test fun waitsTheRepeatInterval() {
        val m = mirror(state = ShowState(lastShownAt = NOW - 5 * 60_000L), tasks = listOf(morning))
        assertFalse(ReminderPlan.shouldPrompt(m, NOW, UTC))
        assertTrue(ReminderPlan.shouldPrompt(m, NOW + 6 * 60_000L, UTC)) // 11 minutes since the last time
    }

    @Test fun staysQuietAtNight() =
        assertFalse(ReminderPlan.shouldPrompt(mirror(tasks = listOf(morning)), at(2026, 12, 5, 23, 30), UTC))

    @Test fun pausesAfterEmergencyExit() {
        val m = mirror(state = ShowState(bypassUntil = NOW + 10 * 60_000L), tasks = listOf(morning))
        assertFalse(ReminderPlan.shouldPrompt(m, NOW, UTC))
    }

    @Test fun startedAndFutureTasks_doNotPrompt() {
        val started = MirrorTask("s", TODAY, Slot.MORNING, started = true)
        val evening = MirrorTask("e", TODAY, Slot.EVENING)
        assertFalse(ReminderPlan.shouldPrompt(mirror(tasks = listOf(started, evening)), NOW, UTC))
    }

    @Test fun next_isTheNextTimeOfDay() {
        val evening = MirrorTask("e", TODAY, Slot.EVENING)
        assertEquals(at(2026, 12, 5, 19, 0), ReminderPlan.next(mirror(tasks = listOf(evening)), NOW, UTC))
    }

    @Test fun next_whenDue_isTheRepeatMoment() {
        val m = mirror(state = ShowState(lastShownAt = NOW), tasks = listOf(morning))
        assertEquals(NOW + 10 * 60_000L, ReminderPlan.next(m, NOW, UTC))
    }

    @Test fun next_isNullWithNothingToDo() = assertNull(ReminderPlan.next(mirror(), NOW, UTC))
}
