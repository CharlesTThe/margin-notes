package app.margin.core

import java.nio.file.Files
import java.time.OffsetDateTime
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NotesFolderTest {
    private val root = createTempDirectory("margin-folder")
    private val at = OffsetDateTime.parse("2026-11-04T08:32:41+01:00")
    private val folder = "2026-11-04 volkskrant - 0832"
    private val meta = ArticleMeta("01JC8Z3K7Q2M4V9T6B1R5X0H8N", null, "de Volkskrant", "de Volkskrant", "be.persgroep.android.news.mobilevk", null, at)

    private fun write(folder: String, name: String, text: String) {
        Files.createDirectories(root.resolve(folder))
        Files.writeString(root.resolve(folder).resolve(name), text)
    }

    private fun twoCaptures() = NoteDocument.newArticle(meta)
        .withCapture(NewCapture("01JC8Z4M2P8R1T5V7X9Y3B6D0F", at, "First thought", "083241-6D0F.png"))
        .withCapture(NewCapture("01JC8ZB1C3E5G7J9K2M4P6R8T0", at.plusMinutes(42), "Second thought\nmore", "091441-R8T0.png"))
        .serialize()

    @Test
    fun findsAnArticleWithItsTimesAndLastNote() {
        write(folder, "$folder.md", twoCaptures())
        val found = NotesFolder(root).articles().single()
        assertEquals(meta.id, found.id)
        assertEquals("$folder/$folder.md", found.notePath)
        assertEquals(folder, found.folder)
        assertEquals("be.persgroep.android.news.mobilevk", found.sourcePackage)
        assertEquals("de Volkskrant", found.sourceApp)
        assertEquals(at, found.firstCaptured)
        assertEquals(at.plusMinutes(42), found.lastCaptured)
        assertEquals("091441-R8T0.png", found.lastScreenshot)
        assertEquals(2, found.captureCount)
        assertEquals("Second thought", found.lastNote)
    }

    @Test
    fun filesThatAreNotMarginNotesAreIgnored() {
        write(folder, "$folder.md", twoCaptures())
        write(folder, "my own notes.md", "# Just mine\n")
        write(folder, ".$folder.md.123.tmp", twoCaptures())
        write("loose", "readme.txt", "hello")
        assertEquals(1, NotesFolder(root).articles().size)
        assertEquals(setOf(folder, "loose"), NotesFolder(root).folderNames())
    }

    @Test
    fun aMissingFolderMeansNoArticlesYet() {
        val missing = NotesFolder(root.resolve("not-there"))
        assertTrue(missing.articles().isEmpty())
        assertTrue(missing.folderNames().isEmpty())
    }

    @Test
    fun newestArticleFirst() {
        write(folder, "$folder.md", twoCaptures())
        val later = "2026-11-05 linkedin - 1915"
        val laterMeta = ArticleMeta("01JC9AAAAAAAAAAAAAAAAAAAAA", null, null, "LinkedIn", "com.linkedin.android", null, at.plusDays(1))
        write(later, "$later.md", NoteDocument.newArticle(laterMeta).withCapture(NewCapture("01JC9BBBBBBBBBBBBBBBBBBBBB", at.plusDays(1), "x", null)).serialize())
        assertEquals(listOf(laterMeta.id, meta.id), NotesFolder(root).articles().map { it.id })
    }
}
