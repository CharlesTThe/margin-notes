package app.margin.core

import java.nio.file.Files
import java.time.OffsetDateTime
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class CaptureSaverTest {
    private val root = createTempDirectory("margin-notes")
    private val outbox = Outbox(createTempDirectory("margin-outbox"))
    private val saver = CaptureSaver(root, outbox)
    private val at = OffsetDateTime.parse("2026-11-13T09:32:10+01:00")
    private val folder = "2026-11-13 volkskrant - 0932"
    private val articleId = "01JC8Z3K7Q2M4V9T6B1R5X0H8N"

    private fun capture(id: String, minutes: Long, text: String, shot: Boolean) = PendingCapture(
        id, at.plusMinutes(minutes), "de Volkskrant", "be.persgroep.android.news.mobilevk", null, null,
        if (shot) Naming.screenshotName(at.plusMinutes(minutes), id) else null, text,
        articleId = articleId, notePath = "$folder/$folder.md", publication = "de Volkskrant",
    )

    private fun note() = Files.readString(root.resolve(folder).resolve("$folder.md"))

    @Test
    fun aNewArticleGetsItsFolderNoteAndScreenshot() {
        val c = capture("01JC8Z4M2P8R1T5V7X9Y3B6D0F", 0, "First thought", shot = true)
        outbox.put(c, byteArrayOf(9, 8, 7))
        assertEquals(listOf<SaveResult>(SaveResult.Saved(c.id)), saver.flush())
        assertTrue(note().contains("First thought"))
        assertTrue(note().contains("![screenshot](${c.screenshotFile})"))
        assertTrue(note().contains("publication: de Volkskrant"))
        assertEquals(listOf<Byte>(9, 8, 7), Files.readAllBytes(root.resolve(folder).resolve(c.screenshotFile!!)).toList())
        assertTrue(outbox.pending().isEmpty())
        assertEquals(null, outbox.screenshotOf(c.id))
    }

    @Test
    fun twoCapturesOnOneArticleEndUpInOneNote() {
        outbox.put(capture("01JC8Z4M2P8R1T5V7X9Y3B6D0F", 0, "First", shot = false))
        outbox.put(capture("01JC8ZB1C3E5G7J9K2M4P6R8T0", 3, "Second", shot = false))
        saver.flush()
        val doc = NoteDocument.parse(note())!!
        assertEquals(2, doc.captures.size)
        assertEquals(articleId, doc.id)
    }

    @Test
    fun aFailedWriteKeepsTheCaptureUntilItCanBeWritten() {
        // A file where the folder should be: the write fails, as it does without file access.
        Files.writeString(root.resolve(folder), "in the way")
        val c = capture("01JC8Z4M2P8R1T5V7X9Y3B6D0F", 0, "Kept", shot = true)
        outbox.put(c, byteArrayOf(1))
        assertIs<SaveResult.Waiting>(saver.flush().single())
        assertEquals(listOf(c.id), outbox.pending().map { it.id })

        Files.delete(root.resolve(folder)) // access is back
        assertEquals(listOf<SaveResult>(SaveResult.Saved(c.id)), saver.flush())
        assertTrue(note().contains("Kept"))
    }

    @Test
    fun aRetryAfterTheNoteWasWrittenDoesNotDuplicateAnything() {
        val c = capture("01JC8Z4M2P8R1T5V7X9Y3B6D0F", 0, "Once", shot = true)
        outbox.put(c, byteArrayOf(1))
        saver.flush()
        outbox.put(c, byteArrayOf(1)) // as if the app died after writing but before removing it from the outbox
        assertEquals(listOf<SaveResult>(SaveResult.Saved(c.id)), saver.flush())
        assertEquals(1, NoteDocument.parse(note())!!.captures.size)
    }

    @Test
    fun oneStuckCaptureDoesNotBlockTheOthers() {
        val other = "2026-11-13 linkedin - 0940"
        Files.writeString(root.resolve(folder), "in the way")
        outbox.put(capture("01JC8Z4M2P8R1T5V7X9Y3B6D0F", 0, "Stuck", shot = false))
        outbox.put(capture("01JC8ZB1C3E5G7J9K2M4P6R8T0", 8, "Fine", shot = false).copy(articleId = "01JC9AAAAAAAAAAAAAAAAAAAAA", notePath = "$other/$other.md"))
        val results = saver.flush()
        assertIs<SaveResult.Waiting>(results[0])
        assertEquals(SaveResult.Saved("01JC8ZB1C3E5G7J9K2M4P6R8T0"), results[1])
    }

    @Test
    fun aSharedLinkWithoutANoteFillsTheArticleAndAddsNoEmptyNote() {
        outbox.put(capture("01JC8Z4M2P8R1T5V7X9Y3B6D0F", 0, "First", shot = false))
        val link = capture("01JC8ZB1C3E5G7J9K2M4P6R8T0", 2, "", shot = false)
            .copy(url = "https://www.volkskrant.nl/nieuws/artikel~b1234/?utm_source=app", title = "Het artikel", linkOnly = true)
        outbox.put(link)
        assertEquals(2, saver.flush().filterIsInstance<SaveResult.Saved>().size)
        val doc = NoteDocument.parse(note())!!
        assertEquals(1, doc.captures.size)
        assertEquals("https://www.volkskrant.nl/nieuws/artikel~b1234/", doc.frontmatter.get("url"))
        assertEquals("Het artikel", doc.frontmatter.get("title"))
        assertTrue(note().contains("captures: 1"))
    }

    @Test
    fun aSharedLinkForANewArticleMakesANoteWithoutCaptures() {
        outbox.put(capture("01JC8ZB1C3E5G7J9K2M4P6R8T0", 0, "", shot = false).copy(url = "https://nos.nl/l/123", title = "Kop", linkOnly = true))
        saver.flush()
        val doc = NoteDocument.parse(note())!!
        assertEquals(0, doc.captures.size)
        assertEquals("https://nos.nl/l/123", doc.frontmatter.get("url"))
        // and a later note with the same link joins it
        val found = NotesFolder(root).articles().single()
        assertEquals(doc.id, found.id)
        assertEquals("https://nos.nl/l/123", found.url)
    }

    @Test
    fun aSharedLinkNeverReplacesALinkTheArticleAlreadyHas() {
        outbox.put(capture("01JC8Z4M2P8R1T5V7X9Y3B6D0F", 0, "First", shot = false).copy(url = "https://nos.nl/a", title = "Echte titel"))
        outbox.put(capture("01JC8ZB1C3E5G7J9K2M4P6R8T0", 2, "", shot = false).copy(url = "https://nos.nl/b", title = "Andere", linkOnly = true))
        saver.flush()
        val doc = NoteDocument.parse(note())!!
        assertEquals("https://nos.nl/a", doc.frontmatter.get("url"))
        assertEquals("Echte titel", doc.frontmatter.get("title"))
    }

    @Test
    fun aFolderNameTakenByAnotherArticleMovesTheCapturesToTheNextFreeName() {
        // Planned while Margin could not see the folder (say, file access off): the name is already another article's.
        val other = NoteDocument.newArticle(ArticleMeta("01JC9OTHERAAAAAAAAAAAAAAAA", null, null, "LinkedIn", "com.linkedin.android", null, at))
        Files.createDirectories(root.resolve(folder))
        Files.writeString(root.resolve(folder).resolve("$folder.md"), other.serialize())
        val before = note()
        val first = capture("01JC8Z4M2P8R1T5V7X9Y3B6D0F", 0, "Mine", shot = true)
        val second = capture("01JC8ZB1C3E5G7J9K2M4P6R8T0", 1, "Also mine", shot = false)
        outbox.put(first, byteArrayOf(1))
        outbox.put(second)
        assertEquals(listOf<SaveResult>(SaveResult.Saved(first.id), SaveResult.Saved(second.id)), saver.flush())
        assertEquals(before, note()) // the other article's note is untouched
        assertFalse(Files.exists(root.resolve(folder).resolve(first.screenshotFile!!)))
        val moved = "$folder 2"
        val doc = NoteDocument.parse(Files.readString(root.resolve(moved).resolve("$moved.md")))!!
        assertEquals(articleId, doc.id)
        assertEquals(listOf(first.id, second.id), doc.captures.map { it.id })
        assertTrue(Files.exists(root.resolve(moved).resolve(first.screenshotFile!!)))
    }

    @Test
    fun aCaptureFollowsItsArticleIntoAFolderYouRenamed() {
        outbox.put(capture("01JC8Z4M2P8R1T5V7X9Y3B6D0F", 0, "First", shot = false))
        saver.flush()
        Files.move(root.resolve(folder), root.resolve("renamed"))
        Files.createDirectories(root.resolve(folder))
        Files.writeString(root.resolve(folder).resolve("$folder.md"), "# Someone else's file\n")
        outbox.put(capture("01JC8ZB1C3E5G7J9K2M4P6R8T0", 5, "Second", shot = false))
        assertIs<SaveResult.Saved>(saver.flush().single())
        val doc = NoteDocument.parse(Files.readString(root.resolve("renamed").resolve("$folder.md")))!!
        assertEquals(2, doc.captures.size)
        assertEquals("# Someone else's file\n", note())
    }

    @Test
    fun noFileAccessIsExplainedInPlainWords() {
        val denied = object : NoteStore by FileNoteStore(root) {
            override fun read(path: String): StoredNote? = throw java.nio.file.AccessDeniedException(path)
        }
        outbox.put(capture("01JC8Z4M2P8R1T5V7X9Y3B6D0F", 0, "x", shot = false))
        val r = assertIs<SaveResult.Waiting>(CaptureSaver(root, outbox, denied).flush().single())
        assertEquals("Margin may not change files in Documents/Margin; turn on All files access in its setup checklist", r.reason)
    }

    @Test
    fun aNoteThatKeepsChangingIsExplainedInPlainWords() {
        val busy = object : NoteStore by FileNoteStore(root) {
            override fun replace(path: String, text: String, expectedVersion: String?) = false
        }
        outbox.put(capture("01JC8Z4M2P8R1T5V7X9Y3B6D0F", 0, "x", shot = false))
        val r = assertIs<SaveResult.Waiting>(CaptureSaver(root, outbox, busy).flush().single())
        assertEquals("the note kept changing while Margin saved, probably the sync app at work", r.reason)
    }

    /** What a failing store says, as the waiting notification shows it. */
    private fun reasonFor(e: Exception): SaveResult.Waiting {
        val failing = object : NoteStore by FileNoteStore(root) {
            override fun read(path: String): StoredNote? = throw e
        }
        outbox.put(capture("01JC8Z4M2P8R1T5V7X9Y3B6D0F", 0, "x", shot = false))
        return assertIs<SaveResult.Waiting>(CaptureSaver(root, outbox, failing).flush().single())
    }

    @Test
    fun aFileInThePlaceOfTheFolderIsExplainedInPlainWords() {
        val r = reasonFor(java.nio.file.FileSystemException("/storage/emulated/0/Documents/Margin/x/x.md", null, "Not a directory"))
        assertEquals("something that is not a folder is in the way of Documents/Margin", r.reason)
        assertTrue("Not a directory" in r.detail)
    }

    @Test
    fun fullStorageIsExplainedInPlainWords() {
        assertEquals("the phone's storage is full", reasonFor(java.io.IOException("write failed: ENOSPC (No space left on device)")).reason)
    }

    @Test
    fun aMissingFolderIsExplainedInPlainWords() {
        assertEquals("a folder Margin writes into was missing; it makes it again on the next try",
            reasonFor(java.nio.file.NoSuchFileException("/storage/emulated/0/Documents/Margin/x")).reason)
    }

    @Test
    fun anUnexpectedProblemKeepsTheTechnicalWordsOutOfTheNotification() {
        val r = reasonFor(IllegalStateException("weird internal state 0x1f"))
        assertEquals("Margin hit an unexpected problem while saving (the details are in its log)", r.reason)
        assertTrue("weird internal state" in r.detail)
    }

    @Test
    fun aSharedLinkAlreadyInTheNoteLeavesItByteForByte() {
        outbox.put(capture("01JC8Z4M2P8R1T5V7X9Y3B6D0F", 0, "First", shot = false).copy(url = "https://nos.nl/a", title = "Echt"))
        saver.flush()
        val before = Files.readAllBytes(root.resolve(folder).resolve("$folder.md"))
        var writes = 0
        val files = FileNoteStore(root)
        val counting = object : NoteStore by files {
            override fun replace(path: String, text: String, expectedVersion: String?) = files.replace(path, text, expectedVersion).also { writes++ }
        }
        outbox.put(capture("01JC8ZB1C3E5G7J9K2M4P6R8T0", 1, "", shot = false).copy(url = "https://nos.nl/a", title = "Ander", linkOnly = true))
        assertEquals(listOf<SaveResult>(SaveResult.Saved("01JC8ZB1C3E5G7J9K2M4P6R8T0")), CaptureSaver(root, outbox, counting).flush())
        assertEquals(0, writes)
        assertTrue(Files.readAllBytes(root.resolve(folder).resolve("$folder.md")).contentEquals(before))
    }

    @Test
    fun aSharedLinkThenANoteEndUpInOneNote() {
        outbox.put(capture("01JC8Z4M2P8R1T5V7X9Y3B6D0F", 0, "", shot = false).copy(url = "https://nos.nl/l/1", title = "Kop", linkOnly = true))
        saver.flush()
        val note = capture("01JC8ZB1C3E5G7J9K2M4P6R8T0", 3, "Later thought", shot = true)
        outbox.put(note, byteArrayOf(1))
        assertEquals(listOf<SaveResult>(SaveResult.Saved(note.id)), saver.flush())
        val doc = NoteDocument.parse(note())!!
        assertEquals(listOf(note.id), doc.captures.map { it.id })
        assertEquals("https://nos.nl/l/1", doc.frontmatter.get("url"))
        assertEquals("Kop", doc.frontmatter.get("title"))
        assertTrue(Files.exists(root.resolve(folder).resolve(note.screenshotFile!!)))
    }

    @Test
    fun aNoteWhoseScreenshotWentMissingIsStillSavedAsANote() {
        val c = capture("01JC8Z4M2P8R1T5V7X9Y3B6D0F", 0, "", shot = true) // no text, and no PNG in the outbox
        outbox.put(c)
        assertEquals(listOf<SaveResult>(SaveResult.Saved(c.id)), saver.flush())
        val doc = NoteDocument.parse(note())!!
        assertEquals(listOf(c.id), doc.captures.map { it.id }) // its own block: never mistaken for a shared link
        assertFalse(note().contains("![screenshot]"))
    }

    @Test
    fun aLaterNoteWithTheSameLinkJoinsTheSharedLinksArticle() {
        outbox.put(capture("01JC8ZB1C3E5G7J9K2M4P6R8T0", 0, "", shot = false).copy(url = "https://nos.nl/l/123", title = "Kop", linkOnly = true))
        saver.flush()
        val notes = NotesFolder(root)
        val found = notes.articles().single()
        assertEquals(0, found.captureCount)
        assertEquals(null, found.lastNote)
        val library = CapturePlanner.Library(notes.articles(), outbox.pending(), notes.folderNames())
        val t = CapturePlanner.suggest("https://nos.nl/l/123?utm_source=x", "com.android.chrome", at.plusHours(3), library) { error("should join") }
        assertEquals(articleId, t.articleId)
        assertEquals("$folder/$folder.md", t.notePath)
    }
}
