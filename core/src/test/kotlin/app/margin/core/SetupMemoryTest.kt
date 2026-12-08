package app.margin.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SetupMemoryTest {
    private val allTicked = setOf(Check.SIDE_BUTTON, Check.SAMSUNG_SLEEP, Check.SYNC_SHARED)

    @Test
    fun theFirstOpenRemembersTheBuildWithoutAReminder() {
        assertEquals(SetupMemory(build = "b1"), SetupMemory().seen("b1"))
    }

    @Test
    fun theSameBuildChangesNothing() {
        val m = SetupMemory("b1", allTicked)
        assertEquals(m, m.seen("b1"))
    }

    @Test
    fun aNewBuildClearsTheSamsungTicksAndReminds() {
        assertEquals(
            SetupMemory("b2", setOf(Check.SYNC_SHARED), updated = true),
            SetupMemory("b1", allTicked).seen("b2"),
        )
    }

    @Test
    fun anUpdateIsOnlyAnUpdateWhenAnEarlierBuildIsKnown() {
        assertFalse(SetupMemory().wasUpdated("b1"))
        assertFalse(SetupMemory("b1").wasUpdated("b1"))
        assertTrue(SetupMemory("b1").wasUpdated("b2"))
    }

    @Test
    fun theReminderEndsOnceEverySamsungSettingIsTickedAgain() {
        val afterUpdate = SetupMemory("b1", allTicked).seen("b2")
        val one = afterUpdate.confirm(Check.SAMSUNG_SLEEP)
        assertTrue(one.updated)
        val both = one.confirm(Check.SIDE_BUTTON)
        assertFalse(both.updated)
        assertEquals(allTicked, both.confirmed)
    }

    @Test
    fun aTickCanBeTakenBack() {
        assertEquals(setOf(Check.SIDE_BUTTON), SetupMemory("b1", allTicked).unconfirm(Check.SAMSUNG_SLEEP).unconfirm(Check.SYNC_SHARED).confirmed)
    }
}
