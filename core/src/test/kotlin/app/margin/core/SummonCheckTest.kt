package app.margin.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SummonCheckTest {
    private val empty = SummonReport(shared = false, openMillis = 5000, gotText = false, gotScreenshot = false)

    @Test
    fun nothingArrivedIsEmpty() = assertEquals(true, SummonCheck.cameEmpty(empty))

    @Test
    fun textOrAScreenshotIsEnough() {
        assertEquals(false, SummonCheck.cameEmpty(empty.copy(gotText = true)))
        assertEquals(false, SummonCheck.cameEmpty(empty.copy(gotScreenshot = true)))
    }

    @Test
    fun aSharedLinkSaysNothing() = assertNull(SummonCheck.cameEmpty(empty.copy(shared = true)))

    @Test
    fun aBarClosedBeforeAndroidCouldAnswerSaysNothing() = assertNull(SummonCheck.cameEmpty(empty.copy(openMillis = 800)))
}
