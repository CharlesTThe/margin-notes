package app.margin.core

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.time.OffsetDateTime
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteExisting
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class IndexerTest {
    private val root = createTempDirectory("margin-index")

    /** Counts how often a note's text is stored, to prove unchanged notes are left alone. */
    private class CountingStore(private val inner: MemoryIndexStore = MemoryIndexStore()) : IndexStore by inner {
        var puts = 0
        override fun put(file: IndexedFile, text: String) {
            puts++
            inner.put(file, text)
        }
    }

    private val store = CountingStore()
    private val indexer = Indexer(root, store)

    private fun noteText(id: String, at: String, text: String): String =
        NoteDocument.newArticle(ArticleMeta(id, null, null, "Chrome", "com.android.chrome", null, OffsetDateTime.parse(at)))
            .withCapture(NewCapture("C$id", OffsetDateTime.parse(at), text, null)).serialize()

    private fun note(folder: String, id: String, at: String, text: String = "a note"): Path {
        val dir = root.resolve(folder).createDirectories()
        return dir.resolve("$folder.md").also { it.writeText(noteText(id, at, text)) }
    }

    @Test
    fun aFirstScanCopiesEveryNoteNewestFirst() {
        note("a", "A", "2026-11-14T08:00:00+01:00")
        note("b", "B", "2026-11-14T09:00:00+01:00")
        assertEquals(RescanResult(read = 2, removed = 0), indexer.rescan())
        assertEquals(listOf("B", "A"), indexer.articles().map { it.id })
    }

    @Test
    fun unchangedFilesAreNotReadAgain() {
        note("a", "A", "2026-11-14T08:00:00+01:00")
        indexer.rescan()
        assertEquals(RescanResult(read = 0, removed = 0), indexer.rescan())
    }

    @Test
    fun aLaptopEditShowsUp() {
        val file = note("a", "A", "2026-11-14T08:00:00+01:00")
        indexer.rescan()
        file.writeText(noteText("A", "2026-11-14T08:00:00+01:00", "changed on the laptop"))
        Files.setLastModifiedTime(file, FileTime.fromMillis(Files.getLastModifiedTime(file).toMillis() + 5000))
        assertEquals(1, indexer.rescan().read)
        assertEquals("changed on the laptop", indexer.articles().single().captures.single().text)
    }

    @Test
    fun aNewTimeWithTheSameContentIsNotStoredAgain() {
        val file = note("a", "A", "2026-11-14T08:00:00+01:00")
        indexer.rescan()
        Files.setLastModifiedTime(file, FileTime.fromMillis(Files.getLastModifiedTime(file).toMillis() + 5000))
        assertEquals(1, indexer.rescan().read)
        assertEquals(1, store.puts)
        assertEquals(0, indexer.rescan().read) // the new time was remembered
    }

    @Test
    fun aDeletedNoteLeavesTheDatabase() {
        val file = note("a", "A", "2026-11-14T08:00:00+01:00")
        indexer.rescan()
        file.deleteExisting()
        assertEquals(RescanResult(read = 0, removed = 1), indexer.rescan())
        assertTrue(indexer.articles().isEmpty())
    }

    @Test
    fun filesThatAreNotMarginNotesAreLeftOutButNotReadAgain() {
        root.resolve("mine").createDirectories().resolve("mine.md").writeText("# My own markdown\n")
        assertEquals(1, indexer.rescan().read)
        assertTrue(indexer.articles().isEmpty())
        assertEquals(0, indexer.rescan().read)
    }

    @Test
    fun hiddenFilesAreIgnored() {
        note("a", "A", "2026-11-14T08:00:00+01:00")
        root.resolve("a").resolve(".a.md").writeText(noteText("H", "2026-11-14T08:00:00+01:00", "hidden"))
        root.resolve(".hidden").createDirectories().resolve("x.md").writeText(noteText("X", "2026-11-14T08:00:00+01:00", "hidden"))
        assertEquals(1, indexer.rescan().read)
    }

    @Test
    fun aMissingFolderKeepsTheDatabase() {
        note("a", "A", "2026-11-14T08:00:00+01:00")
        indexer.rescan()
        root.toFile().deleteRecursively()
        val r = indexer.rescan()
        assertEquals(0, r.read + r.removed)
        assertEquals(listOf("${root.fileName}/"), r.unreadable) // said, so the home screen can show it
        assertEquals(1, indexer.articles().size)
    }

    @Test
    fun anEmptyDatabaseIsRebuiltFromTheFiles() {
        note("a", "A", "2026-11-14T08:00:00+01:00")
        indexer.rescan()
        val fresh = Indexer(root, MemoryIndexStore())
        fresh.rescan()
        assertEquals(indexer.articles(), fresh.articles())
    }

    @Test
    fun anEditWithTheSameSizeAndAnOlderTimeIsStillRead() {
        val f = note("a", "A", "2026-11-14T08:00:00+01:00", text = "aaaa")
        Files.setLastModifiedTime(f, FileTime.fromMillis(2_000_000_000_000))
        indexer.rescan()
        f.writeText(noteText("A", "2026-11-14T08:00:00+01:00", "bbbb"))
        Files.setLastModifiedTime(f, FileTime.fromMillis(1_000_000_000_000)) // the laptop's own, older time
        assertEquals(1, indexer.rescan().read)
        assertEquals("bbbb", indexer.articles().single().captures.single().text)
    }

    @Test
    fun noteFilesThatAreNotMarginNotesAreNamed() {
        note("a", "A", "2026-11-14T08:00:00+01:00")
        root.resolve("b").createDirectories().resolve("b.md").writeText("---\ntitle: broken in Obsidian\n")
        indexer.rescan()
        assertEquals(listOf("b/b.md"), indexer.notMarginNotes())
    }
}
