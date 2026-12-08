package app.margin.core

import java.nio.file.Path
import java.time.OffsetDateTime
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FeedbackTest {
    private val root: Path = createTempDirectory("margin-notes")
    private val at = OffsetDateTime.parse("2026-11-16T09:32:10+01:00")

    private fun note(text: String = "The Delete button is too close to Edit.", screenshot: ByteArray? = byteArrayOf(1, 2, 3)) =
        FeedbackNote(
            id = "c-0123456789ab", at = at, screen = "Article", component = listOf("Note 21:35", "Delete"),
            bounds = Bounds(430, 2038, 544, 2095), text = text, appVersion = "1.0 (1)", screenshot = screenshot,
        )

    @Test
    fun feedbackIsAMarkdownFileThatSaysWhatItIs() {
        val file = FeedbackFolder(root).save(note())
        assertEquals(root.resolve(FeedbackFolder.NAME), file.parent)
        assertEquals("2026-11-16 093210 - article - delete.md", file.name)
        assertEquals(
            """
            ---
            type: margin-feedback
            feedback_id: c-0123456789ab
            created: 2026-11-16T09:32:10+01:00
            resolved: false
            screen: Article
            component: Note 21:35 › Delete
            bounds: 430,2038,544,2095
            app_version: 1.0 (1)
            ---

            # Feedback: Delete

            The Delete button is too close to Edit.

            ![screenshot](2026-11-16 093210 - article - delete.png)
            """.trimIndent() + "\n",
            file.readText(),
        )
        assertContentEquals(byteArrayOf(1, 2, 3), file.resolveSibling("2026-11-16 093210 - article - delete.png").readBytes())
    }

    @Test
    fun feedbackOnTheWholeScreenWithoutAScreenshot() {
        val file = FeedbackFolder(root).save(note(screenshot = null).copy(component = emptyList(), bounds = null))
        assertEquals("2026-11-16 093210 - article - whole-screen.md", file.name)
        val text = file.readText()
        assertTrue("component: Whole screen\n" in text)
        assertTrue("bounds" !in text)
        assertTrue("![screenshot]" !in text)
        assertEquals(listOf(file.name), file.parent.listDirectoryEntries().map { it.name })
    }

    @Test
    fun twoAtTheSameSecondGetTheirOwnFiles() {
        val folder = FeedbackFolder(root)
        val a = folder.save(note())
        val b = folder.save(note("Second thought"))
        assertNotEquals(a, b)
        assertTrue(b.readText().contains("Second thought"))
        assertTrue(b.resolveSibling(b.name.removeSuffix(".md") + ".png").exists())
    }

    @Test
    fun aFeedbackFileIsNeverTakenForANote() {
        val file = FeedbackFolder(root).save(note())
        assertNull(NoteDocument.parse(file.readText()))
        val index = Indexer(root, MemoryIndexStore())
        index.rescan()
        assertTrue(index.articles().isEmpty())
        assertTrue(index.notMarginNotes().isEmpty()) // not reported as a damaged note either
        assertTrue(NotesFolder(root).articles().isEmpty())
    }

    @Test
    fun aLineOfTextThatLooksLikeFrontmatterStaysText() {
        val file = FeedbackFolder(root).save(note("---\ntype: something else\n---"))
        assertTrue(file.readText().startsWith("---\ntype: margin-feedback\n"))
        assertTrue(file.readText().contains("\n---\ntype: something else\n---\n"))
    }

    // --- Picking the component under a finger ----------------------------------------------------------------------

    private val screen = ComponentPicker.Target("Article screen", Bounds(0, 0, 1080, 2340))
    private val card = ComponentPicker.Target("Note 21:35", Bounds(45, 671, 1035, 2100))
    private val delete = ComponentPicker.Target("Delete", Bounds(430, 2038, 544, 2095))
    private val header = ComponentPicker.Target("Article header", Bounds(45, 310, 1035, 600))

    @Test
    fun theSmallestPartUnderTheFingerComesFirstThenTheOnesAroundIt() {
        assertEquals(listOf(delete, card, screen), ComponentPicker.under(480, 2060, listOf(screen, header, card, delete)))
    }

    @Test
    fun aTapOnNoNamedPartFindsNothing() {
        assertEquals(emptyList(), ComponentPicker.under(5, 5, listOf(header, card, delete)))
    }

    @Test
    fun thePathOfAPartRunsFromOutsideIn() {
        assertEquals(listOf("Article screen", "Note 21:35", "Delete"), ComponentPicker.path(delete, listOf(card, delete, screen, header)))
    }
}
