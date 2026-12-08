package app.margin.core

import java.nio.file.Files
import java.nio.file.Path
import java.time.OffsetDateTime
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NoteEditorTest {
    private val root: Path = createTempDirectory("margin-notes")
    private val private: Path = createTempDirectory("margin-private")
    private var clock = OffsetDateTime.parse("2026-11-15T10:00:00+01:00")
    private val bin = Bin(private.resolve("bin"))
    private val editor = NoteEditor(root, bin, private.resolve("journal")) { clock }

    /** An article "folder" with one capture per (id, minute, text); each capture has a screenshot "<id>.png". */
    private fun article(folder: String, vararg captures: Triple<String, Int, String>, preamble: String = ""): String {
        val start = OffsetDateTime.parse("2026-11-04T09:00:00+01:00")
        var doc = NoteDocument.newArticle(ArticleMeta("A-$folder", "Title $folder", "de Volkskrant", "de Volkskrant", "vk", null, start))
        captures.forEach { (id, minute, text) -> doc = doc.withCapture(NewCapture(id, start.plusMinutes(minute.toLong()), text, "$id.png")) }
        val dir = root.resolve(folder).createDirectories()
        val text = doc.serialize().let { if (preamble.isEmpty()) it else it.replaceFirst("---\n\n", "---\n$preamble\n\n") }
        dir.resolve("$folder.md").writeText(text)
        captures.forEach { dir.resolve("${it.first}.png").writeBytes(it.first.toByteArray()) }
        return "$folder/$folder.md"
    }

    private fun doc(path: String) = NoteDocument.parse(root.resolve(path).readText())!!
    private fun ids(path: String) = doc(path).captures.map { it.id }
    private fun text(path: String, id: String) = ArticleView.of(path, doc(path))!!.captures.first { it.id == id }.text
    private fun shot(folder: String, name: String) = root.resolve(folder).resolve(name)

    @Test
    fun anEditChangesOnlyThatCapture() {
        val a = article("a", Triple("C1", 0, "one"), Triple("C2", 5, "two"))
        val before = doc(a).captures[0].lines
        assertIs<EditResult.Done>(editor.editText(a, "C2", "two, better"))
        assertEquals("two, better", text(a, "C2"))
        assertEquals(before, doc(a).captures[0].lines)
    }

    @Test
    fun aCaptureThatIsGoneSaysSo() {
        val a = article("a", Triple("C1", 0, "one"))
        assertEquals(EditResult.Gone(NoteEditor.NOTE_GONE), editor.editText(a, "C9", "x"))
    }

    @Test
    fun aDeleteKeepsTheCaptureAndScreenshotInTheBin() {
        val a = article("a", Triple("C1", 0, "one"), Triple("C2", 5, "two"))
        val done = editor.delete(a, "C1") as EditResult.Done
        assertEquals(listOf("C2"), ids(a))
        assertFalse(shot("a", "C1.png").exists())
        assertTrue(shot("a", "C2.png").exists())
        val entry = bin.entries().single()
        assertEquals(done.binEntry, entry.id)
        assertEquals("C1", entry.block!!.id)
        assertEquals("Title a", entry.articleTitle)
        assertTrue(bin.filesOf(entry.id).resolve("C1.png").exists())
    }

    @Test
    fun undoPutsItBackInItsPlace() {
        val a = article("a", Triple("C1", 0, "one"), Triple("C2", 5, "two"))
        val entry = (editor.delete(a, "C1") as EditResult.Done).binEntry!!
        assertIs<EditResult.Done>(editor.restore(entry))
        assertEquals(listOf("C1", "C2"), ids(a))
        assertEquals("one", text(a, "C1"))
        assertContentEquals("C1".toByteArray(), shot("a", "C1.png").readBytes())
        assertTrue(bin.entries().isEmpty())
    }

    @Test
    fun deletingTheLastCaptureTakesTheEmptyArticleAlongAndUndoBringsItBack() {
        val a = article("a", Triple("C1", 0, "one"))
        val entry = (editor.delete(a, "C1") as EditResult.Done).binEntry!!
        assertFalse(root.resolve("a").exists())
        assertTrue(bin.entries().single().wholeArticle)
        editor.restore(entry)
        assertEquals(listOf("C1"), ids(a))
        assertTrue(shot("a", "C1.png").exists())
    }

    @Test
    fun anArticleWithYourOwnTextStaysWhenItsLastCaptureGoes() {
        val a = article("a", Triple("C1", 0, "one"), preamble = "My summary of this article.")
        editor.delete(a, "C1")
        assertTrue(root.resolve(a).exists())
        assertFalse(bin.entries().single().wholeArticle)
    }

    @Test
    fun aMoveCarriesTheCaptureAndItsScreenshot() {
        val a = article("a", Triple("C1", 0, "one"), Triple("C2", 5, "two"))
        val b = article("b", Triple("C3", 2, "three"))
        assertEquals(EditResult.Done(b), editor.move(a, "C2", b))
        assertEquals(listOf("C1"), ids(a))
        assertEquals(listOf("C3", "C2"), ids(b))
        assertEquals("2", doc(b).frontmatter.get("captures"))
        assertEquals("two", text(b, "C2"))
        assertFalse(shot("a", "C2.png").exists())
        assertContentEquals("C2".toByteArray(), shot("b", "C2.png").readBytes())
    }

    @Test
    fun aMoveRenamesAScreenshotWhoseNameIsTaken() {
        val a = article("a", Triple("C1", 0, "one"), Triple("C2", 5, "two"))
        val b = article("b", Triple("C3", 2, "three"))
        shot("b", "C2.png").writeBytes("another picture".toByteArray())
        editor.move(a, "C2", b)
        assertEquals(listOf("C2-2.png"), ArticleView.of(b, doc(b))!!.captures.first { it.id == "C2" }.screenshots)
        assertContentEquals("another picture".toByteArray(), shot("b", "C2.png").readBytes())
        assertContentEquals("C2".toByteArray(), shot("b", "C2-2.png").readBytes())
    }

    @Test
    fun movingTheOnlyCaptureLeavesNoEmptyArticle() {
        val a = article("a", Triple("C1", 0, "one"))
        val b = article("b", Triple("C3", 2, "three"))
        editor.move(a, "C1", b)
        assertFalse(root.resolve("a").exists())
        val entry = bin.entries().single()
        assertTrue(entry.wholeArticle)
        assertNull(entry.block)
    }

    @Test
    fun aCaptureCanStartANewArticle() {
        val a = article("a", Triple("C1", 0, "one"), Triple("C2", 5, "two"))
        val done = editor.moveToNewArticle(a, "C2") as EditResult.Done
        assertEquals("2026-11-04 de-volkskrant - 0905/2026-11-04 de-volkskrant - 0905.md", done.notePath)
        val moved = doc(done.notePath)
        assertEquals(listOf("C2"), moved.captures.map { it.id })
        assertEquals("de Volkskrant", moved.frontmatter.get("source_app"))
        assertTrue(shot("2026-11-04 de-volkskrant - 0905", "C2.png").exists())
        assertEquals(listOf("C1"), ids(a))
    }

    @Test
    fun theBinForgetsAfterThirtyDays() {
        val a = article("a", Triple("C1", 0, "one"), Triple("C2", 5, "two"))
        editor.delete(a, "C1")
        assertEquals(0, bin.purge(clock.plusDays(29)))
        assertEquals(1, bin.purge(clock.plusDays(31)))
        assertTrue(bin.entries().isEmpty())
    }
}
