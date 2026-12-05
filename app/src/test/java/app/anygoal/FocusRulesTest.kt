package app.anygoal

import app.anygoal.focus.AllowList
import app.anygoal.focus.LockRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FocusRulesTest {
    private val min = 60_000L

    @Test fun noLock_staysNone() = assertEquals(LockRules.NONE, LockRules.effective(0, 0, NOW))

    @Test fun runningLock_isInForce() =
        assertEquals(LockRules.RUNNING, LockRules.effective(LockRules.RUNNING, NOW, NOW + 30 * min))

    @Test fun runningLock_endsAtTheTimeYouChose() {
        val ends = NOW + 60 * min
        assertEquals(LockRules.RUNNING, LockRules.effective(LockRules.RUNNING, NOW, NOW + 59 * min, ends))
        assertEquals(LockRules.NONE, LockRules.effective(LockRules.RUNNING, NOW, NOW + 61 * min, ends))
    }

    @Test fun neverStartedGate_endsByItself() {
        assertEquals(LockRules.GATE, LockRules.effective(LockRules.GATE, NOW, NOW + 10 * min))
        assertEquals(LockRules.NONE, LockRules.effective(LockRules.GATE, NOW, NOW + 21 * min))
    }

    @Test fun anyLock_hasAHardTwoHourCap() =
        assertEquals(LockRules.NONE, LockRules.effective(LockRules.RUNNING, NOW, NOW + 2 * 60 * min + 1))

    @Test fun ownAppAndSystemAndChosenAreAllowed() {
        val always = setOf("com.android.systemui", "com.phone")
        val chosen = setOf("com.ai", "com.files")
        assertTrue(AllowList.isAllowed("app.anygoal", "app.anygoal", chosen, always))
        assertTrue(AllowList.isAllowed("com.phone", "app.anygoal", chosen, always))
        assertTrue(AllowList.isAllowed("com.ai", "app.anygoal", chosen, always))
        assertFalse(AllowList.isAllowed("com.social", "app.anygoal", chosen, always))
    }

    @Test fun limitIsEightIncludingPhone() {
        assertEquals(7, AllowList.MAX_CHOSEN)
        val many = (1..12).map { "com.app$it" }
        assertEquals(7, AllowList.normalize(many, "com.phone").size)
        assertFalse(AllowList.canAdd(many.take(7)))
        assertTrue(AllowList.canAdd(many.take(6)))
    }

    @Test fun phoneIsNeverStoredInTheChosenList() {
        val r = AllowList.normalize(listOf("com.phone", "com.ai", "com.ai"), "com.phone")
        assertEquals(listOf("com.ai"), r)
    }
}
