package app.margin.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Two versions of one note left by a sync conflict, merged by capture id. */
class SyncMergeTest {
    private fun capture(id: String, time: String, text: String) =
        "## $time\n<!-- capture: $id at 2026-11-04T$time:00+01:00 -->\n\n$text\n"

    private fun note(vararg captures: String, tags: String = "[]", preamble: String = "", title: String = "Example") = buildString {
        append("---\nid: A1\nmargin_format: 1\ntitle: $title\nsource_app: de Volkskrant\n")
        append("first_captured: 2026-11-04T08:00:00+01:00\nlast_captured: 2026-11-04T09:00:00+01:00\n")
        append("captures: ${captures.size}\ntags: $tags\n---\n")
        if (preamble.isNotEmpty()) append("\n$preamble\n")
        captures.forEach { append("\n").append(it) }
    }

    private val c1 = capture("C1", "08:00", "First thought.")
    private val c2 = capture("C2", "08:30", "Second thought.")
    private val c3 = capture("C3", "09:00", "Third thought.")

    private fun merged(main: String, copy: String, base: String?): NoteDocument {
        val r = SyncMerge.merge(main, copy, base)
        assertIs<SyncMerge.Result.Merged>(r, "expected a merge, got $r")
        return NoteDocument.parse(r.text)!!
    }

    private fun texts(d: NoteDocument) = ArticleView.of("a/a.md", d)!!.captures.map { it.id to it.text }

    @Test
    fun aCaptureAddedOnEachSideKeepsBothInTimeOrder() {
        val base = note(c2)
        val d = merged(note(c2, c3), note(c1, c2), base)
        assertEquals(listOf("C1", "C2", "C3"), d.captures.map { it.id })
        assertEquals("3", d.frontmatter.get("captures"))
        assertEquals("2026-11-04T08:00:00+01:00", d.frontmatter.get("first_captured"))
        assertEquals("2026-11-04T09:00:00+01:00", d.frontmatter.get("last_captured"))
    }

    @Test
    fun withoutAnEarlierVersionNewCapturesAreStillKept() {
        val d = merged(note(c1, c3), note(c1, c2), base = null)
        assertEquals(listOf("C1", "C2", "C3"), d.captures.map { it.id })
    }

    @Test
    fun aLaptopEditNextToANewPhoneCaptureKeepsBoth() {
        val base = note(c1)
        val laptop = note(capture("C1", "08:00", "First thought, sharpened on the laptop."))
        val phone = note(c1, c2)
        val d = merged(phone, laptop, base)
        assertEquals(listOf("C1" to "First thought, sharpened on the laptop.", "C2" to "Second thought."), texts(d))
        // The other way round gives the same notes.
        assertEquals(texts(d), texts(merged(laptop, phone, base)))
    }

    @Test
    fun aCaptureDeletedOnOneSideStaysDeletedWhenTheEarlierVersionHadIt() {
        val base = note(c1, c2)
        val d = merged(note(c1), note(c1, c2, c3), base)
        assertEquals(listOf("C1", "C3"), d.captures.map { it.id })
    }

    @Test
    fun withoutAnEarlierVersionADeletedCaptureComesBackRatherThanBeingLost() {
        val d = merged(note(c1), note(c1, c2), base = null)
        assertEquals(listOf("C1", "C2"), d.captures.map { it.id })
    }

    @Test
    fun aCaptureDeletedOnOneSideButEditedOnTheOtherIsKept() {
        val base = note(c1, c2)
        val edited = note(c1, capture("C2", "08:30", "Second thought, edited."))
        val d = merged(note(c1), edited, base)
        assertEquals(listOf("C1" to "First thought.", "C2" to "Second thought, edited."), texts(d))
    }

    @Test
    fun theSameCaptureChangedDifferentlyOnBothSidesIsAskedAndNothingIsWritten() {
        val base = note(c1)
        val r = SyncMerge.merge(note(capture("C1", "08:00", "Phone words.")), note(capture("C1", "08:00", "Laptop words.")), base)
        assertIs<SyncMerge.Result.Undecided>(r)
        val choice = r.choices.single()
        assertEquals("C1", choice.captureId)
        assertTrue("Phone words." in choice.main)
        assertTrue("Laptop words." in choice.copy)
    }

    @Test
    fun withoutAnEarlierVersionTwoDifferentTextsAreAsked() {
        val r = SyncMerge.merge(note(capture("C1", "08:00", "One.")), note(capture("C1", "08:00", "Two.")), base = null)
        assertIs<SyncMerge.Result.Undecided>(r)
    }

    @Test
    fun theSameChangeOnBothSidesIsNoConflict() {
        val same = note(capture("C1", "08:00", "Both wrote this."))
        val d = merged(same, same, note(c1))
        assertEquals(listOf("C1" to "Both wrote this."), texts(d))
    }

    @Test
    fun yourTextAboveTheFirstCaptureComesFromTheSideThatChangedIt() {
        val base = note(c1)
        val d = merged(note(c1, c2), note(c1, preamble = "My summary of the article."), base)
        assertTrue(d.preamble.joinToString("").contains("My summary of the article."))
        assertEquals(listOf("C1", "C2"), d.captures.map { it.id })
    }

    @Test
    fun yourTextAboveTheFirstCaptureChangedOnBothSidesIsAsked() {
        val r = SyncMerge.merge(note(c1, preamble = "Phone summary."), note(c1, preamble = "Laptop summary."), note(c1))
        assertIs<SyncMerge.Result.Undecided>(r)
        assertNull(r.choices.single().captureId)
    }

    @Test
    fun tagsAddedOnTheLaptopArriveAndTagsChangedOnBothSidesAreJoined() {
        val base = note(c1)
        val d = merged(note(c1, c2), note(c1, tags = "[economy]"), base)
        assertEquals(listOf("economy"), d.frontmatter.list("tags"))
        val both = merged(note(c1, tags = "[housing]"), note(c1, tags = "[economy]"), base)
        assertEquals(listOf("housing", "economy"), both.frontmatter.list("tags"))
    }

    @Test
    fun aTitleChangedOnOneSideIsTaken() {
        val d = merged(note(c1, c2), note(c1, title = "Better title"), note(c1))
        assertEquals("Better title", d.frontmatter.get("title"))
    }

    @Test
    fun whenNothingDiffersTheNoteIsLeftByteForByte() {
        val text = note(c1, c2)
        val r = SyncMerge.merge(text, text, base = null)
        assertIs<SyncMerge.Result.Merged>(r)
        assertEquals(text, r.text)
    }

    @Test
    fun aCopyThatIsNotTheSameNoteIsRefused() {
        val other = note(c1).replace("id: A1", "id: B2")
        assertIs<SyncMerge.Result.NotTheSameNote>(SyncMerge.merge(note(c1), other, base = null))
        assertIs<SyncMerge.Result.NotTheSameNote>(SyncMerge.merge(note(c1), "just some text\n", base = null))
    }

    @Test
    fun anEarlierVersionOfAnotherNoteIsIgnored() {
        // A base with another id proves nothing: treated as no earlier version, so the deleted capture comes back.
        val d = merged(note(c1), note(c1, c2), note(c1, c2).replace("id: A1", "id: B2"))
        assertEquals(listOf("C1", "C2"), d.captures.map { it.id })
    }

    @Test
    fun windowsLineEndingsInOneVersionDoNotCountAsChanges() {
        val base = note(c1)
        val crlf = note(c1).replace("\n", "\r\n")
        val d = merged(note(c1, c2), crlf, base)
        assertEquals(listOf("C1", "C2"), d.captures.map { it.id })
    }

    @Test
    fun theSyncthingConflictNameIsRecognised() {
        assertTrue(SyncMerge.isConflictCopy("2026-11-04 - vk - huizen.sync-conflict-20261119-101500-ABCDEFG.md"))
        assertTrue(!SyncMerge.isConflictCopy("2026-11-04 - vk - huizen.md"))
    }
}
