package app.margin.core

import java.nio.file.Path
import java.time.OffsetDateTime
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Conflict copies in the notes folder, found and merged. */
class ConflictMergerTest {
    private val root: Path = createTempDirectory("margin-notes")
    private val keep: Path = createTempDirectory("margin-private").resolve("merged")
    private var clock = OffsetDateTime.parse("2026-11-19T10:00:00+01:00")
    private val merger = ConflictMerger(root, keep) { clock }

    private val note = "a/a.md"
    private val copy = "a/a.sync-conflict-20261119-095500-ABCDEFG.md"

    private fun capture(id: String, time: String, text: String) =
        "\n## $time\n<!-- capture: $id at 2026-11-04T$time:00+01:00 -->\n\n$text\n"

    private fun text(vararg captures: String) =
        "---\nid: A1\nmargin_format: 1\ntitle: Example\nfirst_captured: 2026-11-04T08:00:00+01:00\n" +
            "last_captured: 2026-11-04T08:00:00+01:00\ncaptures: ${captures.size}\ntags: []\n---\n" + captures.joinToString("")

    private fun write(path: String, content: String) {
        root.resolve(path).parent.createDirectories()
        root.resolve(path).writeText(content)
    }

    private fun ids(path: String) = NoteDocument.parse(root.resolve(path).readText())!!.captures.map { it.id }

    @Test
    fun aCopyIsMergedIntoItsNoteAndKeptPrivately() {
        write(note, text(capture("C1", "08:00", "One."), capture("C3", "09:00", "Three.")))
        write(copy, text(capture("C1", "08:00", "One."), capture("C2", "08:30", "Two.")))
        val report = merger.mergeAll()
        assertEquals(listOf(copy), report.merged)
        assertEquals(listOf("C1", "C2", "C3"), ids(note))
        assertFalse(root.resolve(copy).exists())
        val kept = keep.listDirectoryEntries().single()
        assertTrue(kept.readText().contains("Two."))
    }

    @Test
    fun twoCopiesOfOneNoteAreBothMerged() {
        write(note, text(capture("C1", "08:00", "One.")))
        write(copy, text(capture("C1", "08:00", "One."), capture("C2", "08:30", "Two.")))
        write("a/a.sync-conflict-20261119-095800-HIJKLMN.md", text(capture("C1", "08:00", "One."), capture("C3", "09:00", "Three.")))
        assertEquals(2, merger.mergeAll().merged.size)
        assertEquals(listOf("C1", "C2", "C3"), ids(note))
    }

    @Test
    fun aCopyThatNeedsAChoiceStaysAndIsSettledByTheChoice() {
        write(note, text(capture("C1", "08:00", "Phone words.")))
        write(copy, text(capture("C1", "08:00", "Laptop words."), capture("C2", "08:30", "Two.")))
        val open = merger.mergeAll().open.single()
        assertTrue(root.resolve(copy).exists())
        assertEquals(note, open.notePath)

        assertTrue(merger.choose(open, open.choices.single(), useCopy = true))
        assertEquals(listOf(copy), merger.mergeAll().merged)
        val d = NoteDocument.parse(root.resolve(note).readText())!!
        assertEquals(listOf("C1", "C2"), d.captures.map { it.id })
        assertTrue(d.serialize().contains("Laptop words."))
        assertFalse(d.serialize().contains("Phone words."))
    }

    @Test
    fun choosingTheMainVersionWorksToo() {
        write(note, text(capture("C1", "08:00", "Phone words.")))
        write(copy, text(capture("C1", "08:00", "Laptop words.")))
        val open = merger.mergeAll().open.single()
        assertTrue(merger.choose(open, open.choices.single(), useCopy = false))
        merger.mergeAll()
        assertTrue(root.resolve(note).readText().contains("Phone words."))
        assertFalse(root.resolve(copy).exists())
    }

    @Test
    fun aCopyWithoutItsNoteOrOfAnotherNoteIsLeftAlone() {
        write("b/b.sync-conflict-20261119-095500-ABCDEFG.md", text(capture("C1", "08:00", "One.")))
        write(note, text(capture("C1", "08:00", "One.")))
        write(copy, text(capture("C9", "08:00", "Other.")).replace("id: A1", "id: B2"))
        val report = merger.mergeAll()
        assertTrue(report.merged.isEmpty() && report.open.isEmpty())
        assertTrue(root.resolve(copy).exists())
        assertTrue(root.resolve("b/b.sync-conflict-20261119-095500-ABCDEFG.md").exists())
    }

    @Test
    fun aNoteYouCopiedYourselfIsNotMerged() {
        write(note, text(capture("C1", "08:00", "One.")))
        write("a/a copy.md", text(capture("C1", "08:00", "One."), capture("C2", "08:30", "Two.")))
        assertTrue(merger.mergeAll().merged.isEmpty())
        assertEquals(listOf("C1"), ids(note))
    }

    @Test
    fun onlyTheNamedArticlesCopiesAreMerged() {
        write(note, text(capture("C1", "08:00", "One.")))
        write(copy, text(capture("C1", "08:00", "One."), capture("C2", "08:30", "Two.")))
        write("b/b.md", text(capture("D1", "08:00", "One.")).replace("id: A1", "id: B1"))
        write("b/b.sync-conflict-20261119-095500-ABCDEFG.md", text(capture("D1", "08:00", "One."), capture("D2", "08:30", "Two.")).replace("id: A1", "id: B1"))
        assertEquals(listOf(copy), merger.mergeAll(note).merged)
        assertTrue(root.resolve("b/b.sync-conflict-20261119-095500-ABCDEFG.md").exists())
    }

    @Test
    fun keptCopiesAreForgottenAfterThirtyDays() {
        write(note, text(capture("C1", "08:00", "One.")))
        write(copy, text(capture("C1", "08:00", "One."), capture("C2", "08:30", "Two.")))
        merger.mergeAll()
        clock = clock.plusDays(29)
        assertEquals(0, merger.purge())
        clock = clock.plusDays(2)
        assertEquals(1, merger.purge())
    }

    @Test
    fun theSyncthingNameLeadsBackToTheNote() {
        assertEquals("2026-11-04 - vk - huizen.md", SyncMerge.originalName("2026-11-04 - vk - huizen.sync-conflict-20261119-101500-ABCDEFG.md"))
    }
}
