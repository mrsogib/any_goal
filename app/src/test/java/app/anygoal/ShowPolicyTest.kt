package app.anygoal

import app.anygoal.engine.*
import app.anygoal.model.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ShowPolicyTest {
    private val noon = at(2026, 12, 3, 12, 0)
    private fun decide(s: UserSettings, st: ShowState, now: Long = noon) = ShowPolicy.shouldShow(s, st, now, UTC)

    @Test fun firstOpenOfDay_shows_thenNot() {
        val s = UserSettings()
        assertEquals(ShowReason.FIRST_OPEN_TODAY, decide(s, ShowState()).reason)
        val v = Decisions.markShown(Vault.empty(noon), noon, ShowReason.FIRST_OPEN_TODAY, UTC)
        assertEquals(false, decide(s, v.state, noon + 60_000).show)
        assertEquals(true, decide(s, v.state, noon + DAY).show)
    }

    @Test fun quietHours_blockEvenWithTriggers() {
        val d = decide(UserSettings(), ShowState(), at(2026, 12, 3, 23, 0))
        assertEquals(ShowReason.QUIET_HOURS, d.reason)
        assertEquals(ShowReason.QUIET_HOURS, decide(UserSettings(), ShowState(), at(2026, 12, 3, 6, 30)).reason)
    }

    @Test fun skipToday_blocks() =
        assertEquals(ShowReason.SKIPPED_TODAY, decide(UserSettings(), ShowState(skipUntil = noon + 1000)).reason)

    @Test fun bypassCooldown_blocks() =
        assertEquals(ShowReason.BYPASS_COOLDOWN, decide(UserSettings(), ShowState(bypassUntil = noon + 1000)).reason)

    @Test fun manualOnly_neverAuto() =
        assertEquals(ShowReason.MANUAL_ONLY, decide(UserSettings(manualOnly = true), ShowState()).reason)

    @Test fun everyNHours() {
        val s = UserSettings(triggerFirstOpen = false, triggerEveryN = true, everyNHours = 2)
        val today = noon.toString().let { java.time.Instant.ofEpochMilli(noon).atZone(UTC).toLocalDate().toString() }
        assertEquals(true, decide(s, ShowState(lastShownAt = noon - 3 * 3_600_000L, lastFirstOpenDate = today)).show)
        assertEquals(false, decide(s, ShowState(lastShownAt = noon - 3_600_000L, lastFirstOpenDate = today)).show)
    }

    @Test fun eveningReview_onceADay() {
        val s = UserSettings(triggerFirstOpen = false, triggerEvening = true, eveningMinutes = 20 * 60)
        val t = at(2026, 12, 3, 20, 30)
        assertEquals(ShowReason.EVENING_REVIEW, decide(s, ShowState(), t).reason)
        val v = Decisions.markShown(Vault.empty(t), t, ShowReason.EVENING_REVIEW, UTC)
        assertEquals(false, decide(s, v.state, t + 60_000).show)
    }

    @Test fun beforeFocusTime_window() {
        val s = UserSettings(triggerFirstOpen = false, triggerFocus = true, focusMinutes = 13 * 60)
        assertEquals(ShowReason.BEFORE_FOCUS, decide(s, ShowState(), at(2026, 12, 3, 12, 40)).reason)
        assertEquals(false, decide(s, ShowState(), at(2026, 12, 3, 11, 0)).show)
    }

    @Test fun reminderPlan_picksEarliestAndRespectsManualOnly() {
        val m = Mirror(UserSettings(triggerFirstOpen = true, triggerEvening = true), ShowState())
        val next = ReminderPlan.next(m, noon, UTC)
        assertEquals(at(2026, 12, 3, 20, 0), next)
        assertNull(ReminderPlan.next(m.copy(settings = m.settings.copy(manualOnly = true)), noon, UTC))
        assertNotNull(ReminderPlan.next(m, at(2026, 12, 3, 21, 0), UTC))
    }

    @Test fun scheduleOptions_areInTheFuture() {
        ScheduleOptions.list(noon, UTC).forEach { assertEquals(true, it.second > noon) }
    }
}
