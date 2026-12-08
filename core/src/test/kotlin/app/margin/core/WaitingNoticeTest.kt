package app.margin.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WaitingNoticeTest {
    @Test
    fun nothingWaitingMeansNoNotice() = assertNull(WaitingNotice.of(emptyList()))

    @Test
    fun oneNote() {
        assertEquals(
            Notice("Saved on phone, not yet in your folder", "1 note is waiting: no space left. Margin keeps trying."),
            WaitingNotice.of(listOf(SaveResult.Waiting("a", "no space left"))),
        )
    }

    @Test
    fun severalNotesNameEachReasonOnce() {
        val n = WaitingNotice.of(listOf(SaveResult.Waiting("a", "x"), SaveResult.Waiting("b", "x"), SaveResult.Waiting("c", "y")))
        assertEquals("3 notes are waiting: x; y. Margin keeps trying.", n?.text)
    }
}
