package app.margin.core

import java.nio.file.Files
import java.time.OffsetDateTime
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OutboxTest {
    private val dir = createTempDirectory("margin-outbox")
    private val at = OffsetDateTime.parse("2026-11-04T08:32:41+01:00")

    private fun pending(id: String, minutes: Long, text: String, url: String? = null) = PendingCapture(
        id, at.plusMinutes(minutes), "de Volkskrant", "be.persgroep.android.news.mobilevk", url, null, "083241-${id.takeLast(4)}.png", text,
        articleId = "01JC8Z3K7Q2M4V9T6B1R5X0H8N", notePath = "2026-11-04 volkskrant - 0832/2026-11-04 volkskrant - 0832.md", publication = "de Volkskrant",
    )

    @Test
    fun aCaptureSurvivesARestart() {
        val c = pending("01JC8Z4M2P8R1T5V7X9Y3B6D0F", 0, "Eerste regel\nTweede regel met één ë", "https://nos.nl/a")
        Outbox(dir).put(c)
        assertEquals(listOf(c), Outbox(dir).pending()) // a fresh Outbox on the same folder, as after the app restarts
    }

    @Test
    fun pendingCapturesComeOutOldestFirst() {
        val box = Outbox(dir)
        box.put(pending("01JC8Z4QAAAAAAAAAAAAAAK4Q2", 5, "later"))
        box.put(pending("01JC8Z4M2P8R1T5V7X9Y3B6D0F", 0, "earlier"))
        assertEquals(listOf("earlier", "later"), box.pending().map { it.text })
    }

    @Test
    fun removedOnlyWhenAskedSoAFailedWriteKeepsIt() {
        val box = Outbox(dir)
        box.put(pending("01JC8Z4M2P8R1T5V7X9Y3B6D0F", 0, "x"))
        // The note write failed: nothing removes it, so it is still waiting.
        assertEquals(1, box.pending().size)
        box.remove("01JC8Z4M2P8R1T5V7X9Y3B6D0F")
        assertTrue(box.pending().isEmpty())
    }

    @Test
    fun aDamagedFileDoesNotBlockTheOthersAndIsKept() {
        val box = Outbox(dir)
        box.put(pending("01JC8Z4M2P8R1T5V7X9Y3B6D0F", 0, "goed"))
        java.nio.file.Files.write(dir.resolve("01JC8Z4QAAAAAAAAAAAAAAK4Q2.capture"), ByteArray(0)) // empty after a power cut
        assertEquals(listOf("goed"), box.pending().map { it.text })
        assertEquals(listOf("01JC8Z4QAAAAAAAAAAAAAAK4Q2.damaged"), box.damaged())
    }

    @Test
    fun theScreenshotWaitsWithItsCaptureAndGoesWithIt() {
        val box = Outbox(dir)
        val c = pending("01JC8Z4M2P8R1T5V7X9Y3B6D0F", 0, "x")
        box.put(c, byteArrayOf(1, 2, 3))
        assertEquals(listOf<Byte>(1, 2, 3), Files.readAllBytes(box.screenshotOf(c.id)!!).toList())
        box.remove(c.id)
        assertEquals(null, box.screenshotOf(c.id))
    }

    @Test
    fun aCaptureWithoutAScreenshotHasNone() {
        val box = Outbox(dir)
        box.put(pending("01JC8Z4M2P8R1T5V7X9Y3B6D0F", 0, "x"))
        assertEquals(null, box.screenshotOf("01JC8Z4M2P8R1T5V7X9Y3B6D0F"))
    }

    @Test
    fun aFileWithoutAChosenArticleIsSetAside() {
        // Written by an older outbox, which did not record the article yet.
        Files.writeString(dir.resolve("01JC8Z4M2P8R1T5V7X9Y3B6D0F.capture"), "id: 01JC8Z4M2P8R1T5V7X9Y3B6D0F\nat: 2026-11-04T08:32:41+01:00\n\nx")
        val box = Outbox(dir)
        assertTrue(box.pending().isEmpty())
        assertEquals(listOf("01JC8Z4M2P8R1T5V7X9Y3B6D0F.damaged"), box.damaged())
    }

    @Test
    fun aSharedLinkStaysASharedLinkAfterARestart() {
        val c = pending("01JC8Z4M2P8R1T5V7X9Y3B6D0F", 0, "", "https://nos.nl/a").copy(screenshotFile = null, linkOnly = true)
        Outbox(dir).put(c)
        assertEquals(listOf(c), Outbox(dir).pending())
    }

    @Test
    fun aFilePointingOutsideTheNotesFolderIsSetAside() {
        Files.writeString(
            dir.resolve("01JC8Z4M2P8R1T5V7X9Y3B6D0F.capture"),
            "id: 01JC8Z4M2P8R1T5V7X9Y3B6D0F\nat: 2026-11-04T08:32:41+01:00\narticle_id: 01JC8Z3K7Q2M4V9T6B1R5X0H8N\nnote_path: ../elsewhere/x.md\n\nx",
        )
        val box = Outbox(dir)
        assertTrue(box.pending().isEmpty())
        assertEquals(listOf("01JC8Z4M2P8R1T5V7X9Y3B6D0F.damaged"), box.damaged())
    }

    @Test
    fun onlyOneFolderAndOneNoteCountAsANotePath() {
        assertTrue(PendingCapture.isSafeNotePath("2026-11-04 volkskrant - 0832/2026-11-04 volkskrant - 0832.md"))
        listOf("", "x.md", "/a/b.md", "a/../b.md", "../a/b.md", "a/b/c.md", "a/b.txt", "C:/a.md", "a\\b.md").forEach {
            assertFalse(PendingCapture.isSafeNotePath(it), it)
        }
    }

    @Test
    fun aFileThatCannotBeReadNowIsLeftForNextTimeAndReported() {
        val box = Outbox(dir)
        box.put(pending("01JC8Z4M2P8R1T5V7X9Y3B6D0F", 0, "goed"))
        Files.createDirectory(dir.resolve("01JC8Z4QAAAAAAAAAAAAAAK4Q2.capture")) // reading it fails with an IOException
        assertEquals(listOf("goed"), box.pending().map { it.text })
        assertTrue(box.damaged().isEmpty())
        assertEquals(listOf("01JC8Z4QAAAAAAAAAAAAAAK4Q2.capture"), box.unreadable)
        assertTrue(Files.isDirectory(dir.resolve("01JC8Z4QAAAAAAAAAAAAAAK4Q2.capture")))
    }

    @Test
    fun filesBreakingTheCaptureRulesAreSetAside() {
        val head = "at: 2026-11-04T08:32:41+01:00\nnote_path: f/f.md\n"
        Files.writeString(dir.resolve("01JC8Z4M2P8R1T5V7X9Y3B6D0F.capture"), "id: 01JC8Z4M2P8R1T5V7X9Y3B6D0F\n${head}article_id: \n\nx")
        Files.writeString(dir.resolve("01JC8Z4QAAAAAAAAAAAAAAK4Q2.capture"), "id: 01JC8Z4QAAAAAAAAAAAAAAK4Q2\n${head}article_id: 01JC8Z3K7Q2M4V9T6B1R5X0H8N\nkind: link\n\ntext in a link")
        val box = Outbox(dir)
        assertTrue(box.pending().isEmpty())
        assertEquals(2, box.damaged().size)
    }
}
