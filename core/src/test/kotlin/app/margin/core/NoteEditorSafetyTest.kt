package app.margin.core

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.time.Instant
import java.time.OffsetDateTime
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * What a review of the overview and editing found (15 Nov 2026): the laptop changing a note while Margin changes it, a move
 * or restore whose article vanishes half-way, the phone stopping Margin mid-move, and a delete undone byte for byte.
 */
class NoteEditorSafetyTest {
    private val root: Path = createTempDirectory("margin-notes")
    private val private: Path = createTempDirectory("margin-private")
    private val clock = OffsetDateTime.parse("2026-11-15T10:00:00+01:00")
    private val bin = Bin(private.resolve("bin"))
    private val journal = private.resolve("journal")

    /** A note store that lets a test act just before each write, as the laptop's sync might. */
    private inner class HookedStore(private val before: (path: String, n: Int) -> Unit) : NoteStore {
        private val files = FileNoteStore(root)
        private var n = 0
        override fun read(path: String) = files.read(path)
        override fun replace(path: String, text: String, expectedVersion: String?): Boolean {
            before(path, ++n)
            return files.replace(path, text, expectedVersion)
        }
    }

    private fun editor(before: (String, Int) -> Unit = { _, _ -> }) =
        NoteEditor(root, bin, journal, HookedStore(before)) { clock }

    private fun article(folder: String, vararg captures: Triple<String, Int, String>, newline: String = "\n"): String {
        val start = OffsetDateTime.parse("2026-11-04T09:00:00+01:00")
        var doc = NoteDocument.newArticle(ArticleMeta("A-$folder", "Title $folder", "de Volkskrant", "de Volkskrant", "vk", null, start), newline)
        captures.forEach { (id, minute, text) -> doc = doc.withCapture(NewCapture(id, start.plusMinutes(minute.toLong()), text, "$id.png")) }
        val dir = root.resolve(folder).createDirectories()
        dir.resolve("$folder.md").writeText(doc.serialize())
        captures.forEach { dir.resolve("${it.first}.png").writeBytes(it.first.toByteArray()) }
        return "$folder/$folder.md"
    }

    private fun doc(path: String) = NoteDocument.parse(root.resolve(path).readText())!!
    private fun ids(path: String) = doc(path).captures.map { it.id }
    private fun text(path: String, id: String) = ArticleView.of(path, doc(path))!!.captures.first { it.id == id }.text
    private fun laptopEdits(path: String, id: String, text: String) = root.resolve(path).writeText(doc(path).withCaptureText(id, text).serialize())

    // --- An edit never overwrites a laptop edit -------------------------------------------------------------------

    @Test
    fun anEditStartedFromTextTheLaptopHasSinceChangedIsRefused() {
        val a = article("a", Triple("C1", 0, "one"))
        laptopEdits(a, "C1", "one, from the laptop")
        assertEquals(EditResult.Gone(NoteEditor.CHANGED_ELSEWHERE), editor().editText(a, "C1", "one, from the phone", original = "one"))
        assertEquals("one, from the laptop", text(a, "C1"))
    }

    @Test
    fun anEditStartedFromTheCurrentTextIsSaved() {
        val a = article("a", Triple("C1", 0, "one"))
        assertIs<EditResult.Done>(editor().editText(a, "C1", "one, better", original = "one"))
        assertEquals("one, better", text(a, "C1"))
    }

    @Test
    fun aLaptopEditToAnotherNoteThatLandsMidSaveIsKept() {
        val a = article("a", Triple("C1", 0, "one"), Triple("C2", 5, "two"))
        val e = editor { _, n -> if (n == 1) laptopEdits(a, "C2", "two, from the laptop") }
        assertIs<EditResult.Done>(e.editText(a, "C1", "one, from the phone", original = "one"))
        assertEquals("one, from the phone", text(a, "C1"))
        assertEquals("two, from the laptop", text(a, "C2"))
    }

    // --- A delete keeps exactly what it removes, and Undo puts back exactly that -----------------------------------

    @Test
    fun aDeleteStopsWhenTheLaptopChangesThatNoteMeanwhile() {
        val a = article("a", Triple("C1", 0, "one"), Triple("C2", 5, "two"))
        val e = editor { _, n -> if (n == 1) laptopEdits(a, "C1", "one, from the laptop") }
        assertEquals(EditResult.Gone(NoteEditor.CHANGED_ELSEWHERE), e.delete(a, "C1"))
        assertEquals(listOf("C1", "C2"), ids(a))
        assertEquals("one, from the laptop", text(a, "C1"))
        assertTrue(bin.entries().isEmpty())
    }

    @Test
    fun aDeleteThatCannotFinishLeavesNoBinEntry() {
        val a = article("a", Triple("C1", 0, "one"), Triple("C2", 5, "two"))
        val e = editor { _, n -> laptopEdits(a, "C2", "two, laptop $n") }
        assertFailsWith<NoteKeptChangingException> { e.delete(a, "C1") }
        assertEquals(listOf("C1", "C2"), ids(a))
        assertTrue(bin.entries().isEmpty())
    }

    @Test
    fun deleteAndUndoGiveBackTheSameBytes() {
        for (newline in listOf("\n", "\r\n")) for (id in listOf("C1", "C2", "C3")) {
            val folder = "a-$id-${newline.length}"
            val a = article(folder, Triple("C1", 0, "one"), Triple("C2", 5, "two"), Triple("C3", 9, "three"), newline = newline)
            val before = root.resolve(a).readBytes()
            val e = editor()
            val entry = (e.delete(a, id) as EditResult.Done).binEntry!!
            assertIs<EditResult.Done>(e.restore(entry))
            assertContentEquals(before, root.resolve(a).readBytes(), "$id with ${newline.length}-character line ends")
        }
    }

    @Test
    fun aHeadingYouRenamedSurvivesUndo() {
        val a = article("a", Triple("C1", 0, "one"), Triple("C2", 5, "two"))
        root.resolve(a).writeText(root.resolve(a).readText().replaceFirst("## 09:00\n", "## 09:00 Key point\n"))
        val before = root.resolve(a).readBytes()
        val e = editor()
        e.restore((e.delete(a, "C1") as EditResult.Done).binEntry!!)
        assertContentEquals(before, root.resolve(a).readBytes())
    }

    @Test
    fun aHeadingYouRenamedTravelsWithAMove() {
        val a = article("a", Triple("C1", 0, "one"), Triple("C2", 5, "two"))
        val b = article("b", Triple("C3", 2, "three"))
        root.resolve(a).writeText(root.resolve(a).readText().replaceFirst("## 09:05\n", "## 09:05 Key point\n"))
        editor().move(a, "C2", b)
        assertEquals("## 09:05 Key point", Lines.content(doc(b).capture("C2")!!.lines.first()))
    }

    @Test
    fun aScreenshotAnotherCopyOfTheNoteShowsStays() {
        val a = article("a", Triple("C1", 0, "one"), Triple("C2", 5, "two"))
        Files.copy(root.resolve(a), root.resolve("a/a (conflict).md"))
        editor().delete(a, "C1")
        assertTrue(root.resolve("a/C1.png").exists())
    }

    @Test
    fun aNoteThatHoldsTheSameCaptureTwiceIsNotChanged() {
        val a = article("a", Triple("C1", 0, "one"))
        // Duplicated in Obsidian, or kept twice by a sync merge.
        root.resolve(a).writeText(root.resolve(a).readText() + "\n" + doc(a).capture("C1")!!.lines.joinToString(""))
        val before = root.resolve(a).readBytes()
        val b = article("b", Triple("C3", 2, "three"))
        val e = editor()
        assertEquals(EditResult.Gone(NoteEditor.TWICE), e.delete(a, "C1"))
        assertEquals(EditResult.Gone(NoteEditor.TWICE), e.editText(a, "C1", "x"))
        assertEquals(EditResult.Gone(NoteEditor.TWICE), e.move(a, "C1", b))
        assertContentEquals(before, root.resolve(a).readBytes())
    }

    // --- Restore and move never let go of a note before it is safe elsewhere --------------------------------------

    @Test
    fun aRestoreWhoseArticleIsGoneKeepsTheBinEntry() {
        val a = article("a", Triple("C1", 0, "one"), Triple("C2", 5, "two"))
        val entry = (editor().delete(a, "C1") as EditResult.Done).binEntry!!
        root.resolve("a").toFile().deleteRecursively()
        assertEquals(EditResult.Gone(NoteEditor.ARTICLE_GONE), editor().restore(entry))
        assertEquals(1, bin.entries().size)
    }

    @Test
    fun aRestoreWhoseArticleVanishesHalfWayKeepsTheBinEntry() {
        val a = article("a", Triple("C1", 0, "one"), Triple("C2", 5, "two"))
        val entry = (editor().delete(a, "C1") as EditResult.Done).binEntry!!
        val e = editor { _, _ -> Files.deleteIfExists(root.resolve(a)) }
        assertEquals(EditResult.Gone(NoteEditor.ARTICLE_GONE), e.restore(entry))
        assertEquals(1, bin.entries().size)
    }

    @Test
    fun aMoveWhoseTargetVanishesHalfWayKeepsTheNoteWhereItWas() {
        val a = article("a", Triple("C1", 0, "one"), Triple("C2", 5, "two"))
        val b = article("b", Triple("C3", 2, "three"))
        val e = editor { path, _ -> if (path == b) Files.deleteIfExists(root.resolve(b)) }
        assertIs<EditResult.Gone>(e.move(a, "C2", b))
        assertEquals(listOf("C1", "C2"), ids(a))
        assertTrue(root.resolve("a/C2.png").exists())
    }

    @Test
    fun aMoveStoppedBeforeTheTargetIsWrittenIsFinishedAtTheNextOpen() {
        val a = article("a", Triple("C1", 0, "one"), Triple("C2", 5, "two"))
        val b = article("b", Triple("C3", 2, "three"))
        assertIs<EditResult.Gone>(editor { path, _ -> check(path != b) { "phone stopped" } }.move(a, "C2", b))
        val done = editor().finishInterrupted()
        assertEquals(1, done.finished)
        assertEquals(listOf("C1"), ids(a))
        assertEquals(listOf("C3", "C2"), ids(b))
        assertEquals(listOf("C2.png", "C3.png", "b.md"), root.resolve("b").listDirectoryEntries().map { it.fileName.toString() }.sorted())
        assertFalse(root.resolve("a/C2.png").exists())
    }

    @Test
    fun aMoveStoppedAfterTheTargetIsWrittenIsFinishedAtTheNextOpen() {
        val a = article("a", Triple("C1", 0, "one"), Triple("C2", 5, "two"))
        val b = article("b", Triple("C3", 2, "three"))
        assertIs<EditResult.Gone>(editor { path, _ -> check(path != a) { "phone stopped" } }.move(a, "C2", b))
        assertEquals(listOf("C3", "C2"), ids(b))
        assertEquals(listOf("C1", "C2"), ids(a))
        assertEquals(1, editor().finishInterrupted().finished)
        assertEquals(listOf("C1"), ids(a))
        assertEquals(listOf("C3", "C2"), ids(b))
        assertEquals("1", doc(a).frontmatter.get("captures"))
        assertEquals(0, editor().finishInterrupted().finished)
    }

    @Test
    fun aDamagedMoveRecordDoesNotStopTheOthers() {
        val a = article("a", Triple("C1", 0, "one"), Triple("C2", 5, "two"))
        val b = article("b", Triple("C3", 2, "three"))
        assertIs<EditResult.Gone>(editor { path, _ -> check(path != a) { "phone stopped" } }.move(a, "C2", b))
        journal.resolve("C0.move").writeText("") // cut short by a power cut
        val done = editor().finishInterrupted()
        assertEquals(1, done.finished)
        assertEquals(1, done.problems.size)
        assertEquals(listOf("C1"), ids(a))
        assertTrue(journal.listDirectoryEntries().isEmpty())
    }

    // --- The bin ------------------------------------------------------------------------------------------------

    @Test
    fun theBinRefusesAnIdThatIsNotOneOfItsEntries() {
        assertFailsWith<IllegalArgumentException> { bin.remove("") }
        assertFailsWith<IllegalArgumentException> { bin.remove("..") }
        assertTrue(private.resolve("bin").exists())
    }

    @Test
    fun anOldBinEntryThatCannotBeReadIsStillForgotten() {
        val broken = private.resolve("bin/01HALFKEPT000000000000000").createDirectories()
        Files.setLastModifiedTime(broken, FileTime.from(Instant.parse("2026-01-01T00:00:00Z")))
        bin.purge(clock)
        assertFalse(broken.exists())
    }
}
