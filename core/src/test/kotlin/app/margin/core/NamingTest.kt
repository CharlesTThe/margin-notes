package app.margin.core

import java.time.OffsetDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class NamingTest {
    private val morning = OffsetDateTime.parse("2026-11-04T08:32:41+01:00")

    @Test
    fun folderNameFromDateSourceAndTitle() {
        assertEquals("2026-11-04 volkskrant - example-article-title", Naming.folderName(morning, "volkskrant", "Example article title"))
    }

    @Test
    fun missingTitleUsesTheTime() {
        val evening = OffsetDateTime.parse("2026-11-04T19:15:33+01:00")
        assertEquals("2026-11-04 linkedin - 1915", Naming.folderName(evening, "linkedin", null))
        assertEquals("2026-11-04 linkedin - 1915", Naming.folderName(evening, "linkedin", "  "))
    }

    @Test
    fun dutchCharactersLoseTheirAccents() {
        assertEquals("2026-11-04 volkskrant - een-cafe-twee-ideeen", Naming.folderName(morning, "volkskrant", "Één café, twee ideeën"))
    }

    @Test
    fun veryLongTitlesAreCutAtAWordBoundary() {
        val title = "Het kabinet wil de netcongestie aanpakken met een nieuw plan voor de komende tien jaar en meer"
        val name = Naming.folderName(morning, "volkskrant", title)
        val titlePart = name.substringAfter(" - ")
        assertTrue(titlePart.length <= Naming.MAX_TITLE)
        assertEquals("het-kabinet-wil-de-netcongestie-aanpakken-met-een", titlePart)
    }

    @Test
    fun namesNeverEndInASpaceOrFullStop() {
        val name = Naming.folderName(morning, "volkskrant", "Wat nu...")
        assertEquals("2026-11-04 volkskrant - wat-nu", name)
    }

    @Test
    fun noteFileIsNamedAfterItsFolder() {
        assertEquals("2026-11-04 linkedin - 1915.md", Naming.noteFileName("2026-11-04 linkedin - 1915"))
    }

    @Test
    fun screenshotNameIsTimeToTheSecondPlusPartOfTheId() {
        assertEquals("083241-6D0F.png", Naming.screenshotName(morning, "01JC8Z4M2P8R1T5V7X9Y3B6D0F"))
    }

    @Test
    fun twoCapturesInTheSameMinuteGetDifferentScreenshotNames() {
        val first = Naming.screenshotName(morning, "01JC8Z4M2P8R1T5V7X9Y3B6D0F")
        val second = Naming.screenshotName(morning.plusSeconds(20), "01JC8Z4QAAAAAAAAAAAAAAK4Q2")
        assertNotEquals(first, second)
    }

    @Test
    fun headingShowsTheDateAfterMidnight() {
        val first = OffsetDateTime.parse("2026-11-04T23:58:10+01:00")
        assertEquals("## 23:58", Naming.heading(first, first))
        assertEquals("## 2026-11-05 00:03", Naming.heading(first.plusMinutes(5), first))
    }

    @Test
    fun aFreeFolderNameIsKept() {
        assertEquals("2026-11-13 volkskrant - 0932", Naming.uniqueFolder("2026-11-13 volkskrant - 0932", setOf("other")))
    }

    @Test
    fun aTakenFolderNameGetsANumber() {
        val base = "2026-11-13 volkskrant - 0932"
        assertEquals("$base 2", Naming.uniqueFolder(base, setOf(base)))
        assertEquals("$base 3", Naming.uniqueFolder(base, setOf(base, "$base 2")))
    }

    @Test
    fun capitalsDoNotMakeANameFree() {
        // Windows and OneDrive treat these as the same folder.
        assertEquals("2026-11-13 nos-nl - 0932 2", Naming.uniqueFolder("2026-11-13 nos-nl - 0932", setOf("2026-11-13 NOS-nl - 0932")))
    }
}
