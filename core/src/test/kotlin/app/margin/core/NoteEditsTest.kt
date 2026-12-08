package app.margin.core

import java.time.OffsetDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NoteEditsTest {
    private val note = """
        ---
        id: A1
        margin_format: 1
        title: Example
        source_app: de Volkskrant
        source_package: be.persgroep.android.news.mobilevk
        first_captured: 2026-11-04T08:32:41+01:00
        last_captured: 2026-11-04T09:15:02+01:00
        captures: 2
        tags: []
        ---

        ## 08:32
        <!-- capture: C1 at 2026-11-04T08:32:41+01:00 -->

        Your first note.

        ![screenshot](083241-6D0F.png)

        ## 09:15
        <!-- capture: C2 at 2026-11-04T09:15:02+01:00 -->

        A second thought.

        [Link to this spot](https://www.volkskrant.nl/a#alinea-12)

        ![screenshot](091502-R8T0.png)

        > The text it refers to.
        More of my own words, typed in Obsidian.
    """.trimIndent() + "\n"

    private fun doc(text: String = note) = NoteDocument.parse(text)!!
    private fun view(d: NoteDocument) = ArticleView.of("a/a.md", d)!!

    @Test
    fun anEditReplacesOnlyYourTextAndKeepsMarginsLines() {
        val edited = doc().withCaptureText("C2", "Changed my mind,\non two lines.")
        val c = view(edited).captures[1]
        assertEquals("Changed my mind,\non two lines.", c.text)
        assertEquals("https://www.volkskrant.nl/a#alinea-12", c.spotUrl)
        assertEquals(listOf("091502-R8T0.png"), c.screenshots)
        assertEquals("The text it refers to.", c.quote)
        assertEquals(doc().captures[0].lines, edited.captures[0].lines) // the other capture is untouched
        assertEquals("2", edited.frontmatter.get("captures"))
    }

    @Test
    fun anEditCanEmptyTheText() {
        val c = view(doc().withCaptureText("C1", "")).captures[0]
        assertEquals("", c.text)
        assertEquals(listOf("083241-6D0F.png"), c.screenshots)
    }

    @Test
    fun anEditKeepsWindowsLineEndings() {
        val edited = doc(note.replace("\n", "\r\n")).withCaptureText("C1", "New")
        assertEquals(0, Regex("(?<!\r)\n").findAll(edited.serialize()).count())
    }

    @Test
    fun aMarkerLineCannotBeTyped() {
        assertFailsWith<IllegalArgumentException> { doc().withCaptureText("C1", "<!-- capture: X at 2026-11-04T08:32:41+01:00 -->") }
    }

    @Test
    fun removingRecountsAndKeepsTheRest() {
        val left = doc().withoutCapture("C1")
        assertEquals(listOf("C2"), left.captures.map { it.id })
        assertEquals("1", left.frontmatter.get("captures"))
        assertEquals("2026-11-04T09:15:02+01:00", left.frontmatter.get("first_captured"))
        assertEquals(doc().captures[1].lines, left.captures[0].lines)
    }

    private fun block(id: String, at: String, text: String): CaptureBlock {
        val t = OffsetDateTime.parse(at)
        val source = NoteDocument.newArticle(ArticleMeta("S", null, null, "Chrome", "com.android.chrome", null, t))
            .withCapture(NewCapture(id, t, text, "x.png"))
        return source.captures.single()
    }

    @Test
    fun aBlockFromAnotherNoteGoesInByTime() {
        val moved = doc().withBlock(block("C3", "2026-11-04T08:50:00+01:00", "Moved here"))
        assertEquals(listOf("C1", "C3", "C2"), moved.captures.map { it.id })
        assertEquals("## 08:50", Lines.content(moved.captures[1].lines[0]))
        assertEquals("3", moved.frontmatter.get("captures"))
        assertEquals("Moved here", view(moved).captures[1].text)
        assertEquals(listOf("x.png"), view(moved).captures[1].screenshots)
        assertEquals(doc().captures[1].lines, moved.captures[2].lines)
    }

    @Test
    fun aBlockFromAnotherDayGetsADatedHeadingAtTheEnd() {
        val moved = doc().withBlock(block("C3", "2026-11-05T07:00:00+01:00", "Next day"))
        assertEquals("## 2026-11-05 07:00", Lines.content(moved.captures.last().lines[0]))
        assertEquals("2026-11-05T07:00:00+01:00", moved.frontmatter.get("last_captured"))
        assertEquals("Next day", view(moved).captures.last().text)
        assertEquals("More of my own words, typed in Obsidian.", view(moved).captures[1].text.lines().last())
    }

    @Test
    fun aBlockBeforeTheFirstCaptureMovesFirstCapturedBack() {
        val moved = doc().withBlock(block("C0", "2026-11-04T08:00:00+01:00", "Earlier"))
        assertEquals(listOf("C0", "C1", "C2"), moved.captures.map { it.id })
        assertEquals("2026-11-04T08:00:00+01:00", moved.frontmatter.get("first_captured"))
        assertNull(view(moved).captures[0].quote)
    }

    @Test
    fun onlyPicturesInTheArticlesOwnFolderAreScreenshots() {
        val d = doc(note.replace("![screenshot](083241-6D0F.png)",
            "![screenshot](083241-6D0F.png)\n![a](../other/x.png)\n![b](/sdcard/x.png)\n![c](https://example.com/c.png)\n![d](.hidden.png)"))
        assertEquals(listOf("083241-6D0F.png", "091502-R8T0.png"), view(d).captures.flatMap { it.screenshots })
    }

    @Test
    fun aFirstCapturedTimeEditedLaterThanTheNotesStillComesFirst() {
        val d = doc(note.replaceFirst(Regex("first_captured: \\S+"), "first_captured: 2026-12-31T23:00:00+01:00"))
        val v = view(d)
        assertTrue(!v.firstCaptured.isAfter(v.lastCaptured))
    }
}
