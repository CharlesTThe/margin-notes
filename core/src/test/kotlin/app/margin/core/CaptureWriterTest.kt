package app.margin.core

import java.nio.file.Files
import java.nio.file.Path
import java.time.OffsetDateTime
import kotlin.io.path.createTempDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import java.nio.file.attribute.FileTime
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class CaptureWriterTest {
    private val root: Path = createTempDirectory("margin-test")
    private val folder = "2026-11-04 volkskrant - example-article-title"
    private val path = "$folder/$folder.md"
    private val at = OffsetDateTime.parse("2026-11-04T08:32:41+01:00")
    private val meta = ArticleMeta("01JC8Z3K7Q2M4V9T6B1R5X0H8N", "Example article title", "de Volkskrant", "de Volkskrant", "be.persgroep.android.news.mobilevk", null, at)

    private fun capture(id: String, minutes: Long, text: String) = NewCapture(id, at.plusMinutes(minutes), text, null)

    @Test
    fun firstCaptureCreatesFolderAndNote() {
        CaptureWriter(FileNoteStore(root)).append(path, capture("01JC8Z4M2P8R1T5V7X9Y3B6D0F", 0, "Eerste"), { NoteDocument.newArticle(meta) })
        val doc = NoteDocument.parse(root.resolve(path).readText())!!
        assertEquals(1, doc.captures.size)
    }

    @Test
    fun noTemporaryFileIsLeftBehind() {
        CaptureWriter(FileNoteStore(root)).append(path, capture("01JC8Z4M2P8R1T5V7X9Y3B6D0F", 0, "Eerste"), { NoteDocument.newArticle(meta) })
        assertEquals(listOf("$folder.md"), root.resolve(folder).listDirectoryEntries().map { it.name })
    }

    @Test
    fun anEditMadeWhileSavingIsKept() {
        val files = FileNoteStore(root)
        CaptureWriter(files).append(path, capture("01JC8Z4M2P8R1T5V7X9Y3B6D0F", 0, "Eerste"), { NoteDocument.newArticle(meta) })

        // A store that lets the laptop's sync edit the note once, right between Margin's read and its swap.
        var edited = false
        val racing = object : NoteStore by files {
            override fun replace(path: String, text: String, expectedVersion: String?): Boolean {
                if (!edited) {
                    edited = true
                    val file = root.resolve(path)
                    file.writeText(file.readText() + "\nToegevoegd op de laptop.\n")
                }
                return files.replace(path, text, expectedVersion)
            }
        }
        CaptureWriter(racing).append(path, capture("01JC8Z4QAAAAAAAAAAAAAAK4Q2", 10, "Tweede"), { NoteDocument.newArticle(meta) })

        val result = root.resolve(path).readText()
        assertTrue(result.contains("Toegevoegd op de laptop."))
        assertEquals(2, NoteDocument.parse(result)!!.captures.size)
    }

    @Test
    fun givesUpAfterTooManyChanges() {
        val files = FileNoteStore(root)
        val alwaysChanged = object : NoteStore by files {
            override fun replace(path: String, text: String, expectedVersion: String?) = false
        }
        assertFailsWith<NoteChangedTooOftenException> {
            CaptureWriter(alwaysChanged).append(path, capture("01JC8Z4M2P8R1T5V7X9Y3B6D0F", 0, "x"), { NoteDocument.newArticle(meta) })
        }
    }

    @Test
    fun aMissingFolderIsRecreated() {
        val writer = CaptureWriter(FileNoteStore(root))
        writer.append(path, capture("01JC8Z4M2P8R1T5V7X9Y3B6D0F", 0, "Eerste"), { NoteDocument.newArticle(meta) })
        root.resolve(path).toFile().parentFile.deleteRecursively()
        writer.append(path, capture("01JC8Z4QAAAAAAAAAAAAAAK4Q2", 5, "Tweede"), { NoteDocument.newArticle(meta) })
        assertTrue(Files.exists(root.resolve(path)))
    }

    @Test
    fun theSameCaptureIsNeverAddedTwice() {
        val writer = CaptureWriter(FileNoteStore(root))
        val c = capture("01JC8Z4M2P8R1T5V7X9Y3B6D0F", 0, "Eerste")
        writer.append(path, c, { NoteDocument.newArticle(meta) })
        writer.append(path, c, { NoteDocument.newArticle(meta) })
        assertEquals(1, NoteDocument.parse(root.resolve(path).readText())!!.captures.size)
    }

    @Test
    fun refusesToWriteIntoAFileThatIsNotAMarginNote() {
        root.resolve(folder).toFile().mkdirs()
        root.resolve(path).writeText("# My own file\n")
        assertFailsWith<NotAMarginNoteException> {
            CaptureWriter(FileNoteStore(root)).append(path, capture("01JC8Z4M2P8R1T5V7X9Y3B6D0F", 0, "x"), { NoteDocument.newArticle(meta) })
        }
        assertEquals("# My own file\n", root.resolve(path).readText())
    }

    @Test
    fun capturesSavedAtTheSameTimeAreAllKept() {
        val store = FileNoteStore(root)
        val ids = (0 until 8).map { Ulid.generate() }
        val pool = Executors.newFixedThreadPool(8)
        val save = { i: Int -> CaptureWriter(store, maxAttempts = 20).append(path, capture(ids[i], i.toLong(), "Notitie $i"), { NoteDocument.newArticle(meta) }) }
        val futures = ids.indices.map { i -> pool.submit { save(i) } }
        pool.shutdown()
        assertTrue(pool.awaitTermination(30, TimeUnit.SECONDS))
        // Under this much contention a writer may give up (NoteChangedTooOftenException), and on Windows a swap fails with
        // AccessDeniedException while another thread is reading the note (Android does not lock files this way).
        // In the app that capture stays in the outbox and is retried; do the same here. A give-up is allowed, a lost capture is not.
        futures.forEachIndexed { i, f ->
            try {
                f.get()
            } catch (e: java.util.concurrent.ExecutionException) {
                assertTrue(e.cause is NoteChangedTooOftenException || e.cause is java.nio.file.AccessDeniedException, "unexpected: ${e.cause}")
                save(i)
            }
        }
        val doc = NoteDocument.parse(root.resolve(path).readText())!!
        assertEquals(ids.toSet(), doc.captures.map { it.id }.toSet())
        assertEquals(listOf("$folder.md"), root.resolve(folder).listDirectoryEntries().map { it.name })
    }

    @Test
    fun aNoteThatAppearedMeanwhileIsNeverReplacedByANewOne() {
        root.resolve(folder).toFile().mkdirs()
        root.resolve(path).writeText("arrived by sync")
        assertFalse(FileNoteStore(root).replace(path, "new note", expectedVersion = null))
        assertEquals("arrived by sync", root.resolve(path).readText())
        assertEquals(listOf("$folder.md"), root.resolve(folder).listDirectoryEntries().map { it.name })
    }

    @Test
    fun aChangeIsSeenByContentEvenWhenTheFileTimeIsUnchanged() {
        val store = FileNoteStore(root)
        CaptureWriter(store).append(path, capture("01JC8Z4M2P8R1T5V7X9Y3B6D0F", 0, "Eerste"), { NoteDocument.newArticle(meta) })
        val file = root.resolve(path)
        val before = store.read(path)!!
        val time: FileTime = Files.getLastModifiedTime(file)
        file.writeText(file.readText() + "\nToegevoegd.\n")
        Files.setLastModifiedTime(file, time)
        assertFalse(store.replace(path, "overwrite", before.version))
        assertTrue(file.readText().contains("Toegevoegd."))
    }

    @Test
    fun aNoteOfAnotherArticleWithTheSameNameIsNotWrittenInto() {
        CaptureWriter(FileNoteStore(root)).append(path, capture("01JC8Z4M2P8R1T5V7X9Y3B6D0F", 0, "Eerste"), { NoteDocument.newArticle(meta) })
        val before = root.resolve(path).readText()
        val other = meta.copy(id = "01JC8Z9AAAAAAAAAAAAAAAAAAA")
        assertFailsWith<NoteBelongsToAnotherArticleException> {
            CaptureWriter(FileNoteStore(root)).append(path, capture("01JC8Z4QAAAAAAAAAAAAAAK4Q2", 1, "Ander artikel"), { NoteDocument.newArticle(other) })
        }
        assertEquals(before, root.resolve(path).readText())
    }

    @Test
    fun aNoteThatIsNotValidUtf8IsRefusedNotDamaged() {
        CaptureWriter(FileNoteStore(root)).append(path, capture("01JC8Z4M2P8R1T5V7X9Y3B6D0F", 0, "Eerste"), { NoteDocument.newArticle(meta) })
        val file = root.resolve(path)
        val bytes = Files.readAllBytes(file) + byteArrayOf(0xE9.toByte(), 0x0A) // "é" as saved by an old Windows editor
        Files.write(file, bytes)
        assertFailsWith<UnreadableNoteException> {
            CaptureWriter(FileNoteStore(root)).append(path, capture("01JC8Z4QAAAAAAAAAAAAAAK4Q2", 1, "Tweede"), { NoteDocument.newArticle(meta) })
        }
        assertTrue(Files.readAllBytes(file).contentEquals(bytes))
    }

    @Test
    fun aTitleWithLineBreaksStaysOneHeaderLine() {
        val broken = meta.copy(title = "Deel 1\n---\nDeel 2")
        CaptureWriter(FileNoteStore(root)).append(path, capture("01JC8Z4M2P8R1T5V7X9Y3B6D0F", 0, "Eerste"), { NoteDocument.newArticle(broken) })
        val doc = NoteDocument.parse(root.resolve(path).readText())!!
        assertEquals("Deel 1 --- Deel 2", doc.frontmatter.get("title"))
        assertEquals(meta.id, doc.id)
        assertEquals(1, doc.captures.size)
    }
}
