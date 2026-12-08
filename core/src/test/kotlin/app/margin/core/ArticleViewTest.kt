package app.margin.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ArticleViewTest {
    // The PRD's example note, with the two captures in the opposite order in the file and your own lines in the earlier one (C1).
    private val note = """
        ---
        id: A1
        margin_format: 1
        title: Example article title
        publication: de Volkskrant
        source_app: de Volkskrant
        source_package: be.persgroep.android.news.mobilevk
        url: https://www.volkskrant.nl/a
        author:
        published:
        first_captured: 2026-11-04T08:32:41+01:00
        last_captured: 2026-11-04T09:15:02+01:00
        captures: 2
        tags: [energie, netcongestie]
        ---

        ## 09:15
        <!-- capture: C2 at 2026-11-04T09:15:02+01:00 -->

        A second thought,
        on two lines.

        [Link to this spot](https://www.volkskrant.nl/a#alinea-12)

        ![screenshot](091502-R8T0.png)

        > The text it refers to.

        ## 08:32
        <!-- capture: C1 at 2026-11-04T08:32:41+01:00 -->

        Your first note.

        ### My own heading
        More of my own words.

        ![screenshot](083241-6D0F.png)
    """.trimIndent() + "\n"

    private fun view(text: String = note) = ArticleView.of("2026-11-04 volkskrant - example/x.md", NoteDocument.parse(text)!!)!!

    @Test
    fun readsTheArticle() {
        val a = view()
        assertEquals("Example article title", a.displayTitle)
        assertEquals("de Volkskrant", a.publication)
        assertEquals("https://www.volkskrant.nl/a", a.url)
        assertEquals(listOf("energie", "netcongestie"), a.tags)
        assertEquals("2026-11-04 volkskrant - example", a.folder)
    }

    @Test
    fun notesAreOldestFirst() {
        assertEquals(listOf("C1", "C2"), view().captures.map { it.id })
    }

    @Test
    fun eachNoteKeepsItsSpotScreenshotAndQuoteApart() {
        val c = view().captures[1]
        assertEquals("A second thought,\non two lines.", c.text)
        assertEquals("https://www.volkskrant.nl/a#alinea-12", c.spotUrl)
        assertEquals(listOf("091502-R8T0.png"), c.screenshots)
        assertEquals("The text it refers to.", c.quote)
    }

    @Test
    fun yourOwnLinesStayInTheNote() {
        val c = view().captures[0]
        assertEquals("Your first note.\n\n### My own heading\nMore of my own words.", c.text)
        assertEquals(listOf("083241-6D0F.png"), c.screenshots)
        assertNull(c.quote)
        assertNull(c.spotUrl)
    }

    @Test
    fun anUntitledArticleIsNamedBySourceAndTime() {
        assertEquals("de Volkskrant · 08:32", view(note.replace("title: Example article title", "title:")).displayTitle)
    }
}
