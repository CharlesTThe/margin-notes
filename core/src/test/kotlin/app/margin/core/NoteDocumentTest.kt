package app.margin.core

import java.time.OffsetDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NoteDocumentTest {
    private fun note(vararg lines: String, newline: String = "\n") = lines.joinToString(newline, postfix = newline)

    /** The example note from the PRD, Data model, line for line. */
    private val prdExample = note(
        "---",
        "id: 01JC8Z3K7Q2M4V9T6B1R5X0H8N",
        "margin_format: 1",
        "title: Example article title",
        "publication: de Volkskrant",
        "source_app: de Volkskrant",
        "source_package: be.persgroep.android.news.mobilevk",
        "url: https://www.volkskrant.nl/...",
        "author:",
        "published:",
        "first_captured: 2026-11-04T08:32:41+01:00",
        "last_captured: 2026-11-04T09:15:02+01:00",
        "captures: 2",
        "tags: []",
        "---",
        "",
        "## 08:32",
        "<!-- capture: 01JC8Z4M2P8R1T5V7X9Y3B6D0F at 2026-11-04T08:32:41+01:00 -->",
        "",
        "Your first note, exactly as typed or dictated.",
        "",
        "![screenshot](083241-6D0F.png)",
        "",
        "> The text Margin read off the screenshot, with the app's top and bottom bars trimmed.",
        "",
        "## 09:15",
        "<!-- capture: 01JC8ZB1C3E5G7J9K2M4P6R8T0 at 2026-11-04T09:15:02+01:00 -->",
        "",
        "A second thought, further into the same article.",
        "",
        "![screenshot](091502-R8T0.png)",
        "",
        "> The text it refers to.",
    )

    private val at0832 = OffsetDateTime.parse("2026-11-04T08:32:41+01:00")

    private fun meta(title: String? = "Example article title", url: String? = null) = ArticleMeta(
        id = "01JC8Z3K7Q2M4V9T6B1R5X0H8N", title = title, publication = "de Volkskrant", sourceApp = "de Volkskrant",
        sourcePackage = "be.persgroep.android.news.mobilevk", url = url, firstCaptured = at0832,
    )

    @Test
    fun prdExampleReadsTwoCaptures() {
        val doc = assertNotNull(NoteDocument.parse(prdExample))
        assertEquals("01JC8Z3K7Q2M4V9T6B1R5X0H8N", doc.id)
        assertEquals(listOf("01JC8Z4M2P8R1T5V7X9Y3B6D0F", "01JC8ZB1C3E5G7J9K2M4P6R8T0"), doc.captures.map { it.id })
        assertEquals(OffsetDateTime.parse("2026-11-04T09:15:02+01:00"), doc.captures[1].at)
        assertEquals("## 09:15\n", doc.captures[1].lines.first())
    }

    @Test
    fun prdExampleRoundTripsIdentically() {
        assertEquals(prdExample, NoteDocument.parse(prdExample)!!.serialize())
    }

    @Test
    fun notesWithoutAMarginIdAreIgnored() {
        assertNull(NoteDocument.parse("# Just a note\n\nNo frontmatter here.\n"))
        assertNull(NoteDocument.parse(note("---", "title: Mine", "---", "", "Text")))
    }

    @Test
    fun newArticleWithFirstCaptureMatchesTheFormat() {
        val doc = NoteDocument.newArticle(meta()).withCapture(
            NewCapture("01JC8Z4M2P8R1T5V7X9Y3B6D0F", at0832, "Your first note.", "083241-6D0F.png"),
        )
        val expected = note(
            "---",
            "id: 01JC8Z3K7Q2M4V9T6B1R5X0H8N",
            "margin_format: 1",
            "title: Example article title",
            "publication: de Volkskrant",
            "source_app: de Volkskrant",
            "source_package: be.persgroep.android.news.mobilevk",
            "url:",
            "author:",
            "published:",
            "first_captured: 2026-11-04T08:32:41+01:00",
            "last_captured: 2026-11-04T08:32:41+01:00",
            "captures: 1",
            "tags: []",
            "---",
            "",
            "## 08:32",
            "<!-- capture: 01JC8Z4M2P8R1T5V7X9Y3B6D0F at 2026-11-04T08:32:41+01:00 -->",
            "",
            "Your first note.",
            "",
            "![screenshot](083241-6D0F.png)",
        )
        assertEquals(expected, doc.serialize())
    }

    @Test
    fun appendingUpdatesLastCapturedAndCount() {
        val later = OffsetDateTime.parse("2026-11-04T10:00:00+01:00")
        val doc = NoteDocument.parse(prdExample)!!.withCapture(NewCapture("01JC9000000000000000000000", later, "Third.", null))
        assertEquals("2026-11-04T10:00:00+01:00", doc.frontmatter.get("last_captured"))
        assertEquals("2026-11-04T08:32:41+01:00", doc.frontmatter.get("first_captured"))
        assertEquals("3", doc.frontmatter.get("captures"))
        assertTrue(doc.serialize().startsWith(prdExample.substringBefore("last_captured")))
        assertTrue(doc.serialize().endsWith("> The text it refers to.\n\n## 10:00\n<!-- capture: 01JC9000000000000000000000 at 2026-11-04T10:00:00+01:00 -->\n\nThird.\n"))
    }

    @Test
    fun missingTitleIsFilledInByALaterCapture() {
        val doc = NoteDocument.newArticle(meta(title = null))
        assertEquals("", doc.frontmatter.get("title"))
        val filled = doc.withCapture(NewCapture("01JC8Z4M2P8R1T5V7X9Y3B6D0F", at0832, "Note", null, title = "Kabinet: nieuw plan"))
        assertEquals("Kabinet: nieuw plan", filled.frontmatter.get("title"))
        assertTrue(filled.serialize().contains("title: \"Kabinet: nieuw plan\"\n"))
    }

    @Test
    fun eachCaptureKeepsItsOwnSpotLinkInOneNote() {
        val doc = NoteDocument.newArticle(meta()).withCapture(
            NewCapture("01JC8Z4M2P8R1T5V7X9Y3B6D0F", at0832, "Eerste", "083241-6D0F.png", url = "https://www.volkskrant.nl/a~b1/?utm_source=x#alinea-2"),
        ).withCapture(
            NewCapture("01JC8Z4QAAAAAAAAAAAAAAK4Q2", at0832.plusMinutes(4), "Tweede", null, url = "https://www.volkskrant.nl/a~b1/#reactie-7"),
        )
        assertEquals("https://www.volkskrant.nl/a~b1/", doc.frontmatter.get("url"))
        assertEquals(
            listOf("https://www.volkskrant.nl/a~b1/#alinea-2", "https://www.volkskrant.nl/a~b1/#reactie-7"),
            doc.captures.map { it.spotUrl },
        )
        assertTrue(doc.serialize().contains(
            "<!-- capture: 01JC8Z4M2P8R1T5V7X9Y3B6D0F at 2026-11-04T08:32:41+01:00 -->\n\nEerste\n\n" +
                "[Link to this spot](https://www.volkskrant.nl/a~b1/#alinea-2)\n\n![screenshot](083241-6D0F.png)\n",
        ))
        assertEquals(doc.serialize(), NoteDocument.parse(doc.serialize())!!.serialize())
    }

    @Test
    fun aUrlWithoutFragmentWritesNoSpotLink() {
        val doc = NoteDocument.newArticle(meta()).withCapture(
            NewCapture("01JC8Z4M2P8R1T5V7X9Y3B6D0F", at0832, "Eerste", null, url = "https://nos.nl/artikel/1?utm_source=x"),
        )
        assertNull(doc.captures[0].spotUrl)
        assertFalse(doc.serialize().contains("Link to this spot"))
    }

    @Test
    fun aFragmentOnlyUrlFillsNothingAndWritesNoSpotLink() {
        val doc = NoteDocument.newArticle(meta()).withCapture(
            NewCapture("01JC8Z4M2P8R1T5V7X9Y3B6D0F", at0832, "Eerste", null, url = "#reacties"),
        )
        assertEquals("", doc.frontmatter.get("url"))
        assertNull(doc.captures[0].spotUrl)
    }

    @Test
    fun aTitleYouEditedIsNeverOverwritten() {
        val edited = prdExample.replace("title: Example article title", "title: Mijn eigen titel")
        val doc = NoteDocument.parse(edited)!!.withCapture(NewCapture("01JC9000000000000000000000", at0832.plusHours(2), "x", null, title = "Example article title"))
        assertEquals("Mijn eigen titel", doc.frontmatter.get("title"))
    }

    @Test
    fun laterCaptureFillsAnEmptyUrlWithoutTrackingCodes() {
        val doc = NoteDocument.newArticle(meta()).withCapture(
            NewCapture("01JC8Z4M2P8R1T5V7X9Y3B6D0F", at0832, "Note", null, url = "https://www.volkskrant.nl/a~b1/?utm_source=x"),
        )
        assertEquals("https://www.volkskrant.nl/a~b1/", doc.frontmatter.get("url"))
    }

    @Test
    fun dutchCharactersSurvive() {
        val doc = NoteDocument.newArticle(meta(title = "Één café, twee ideeën")).withCapture(
            NewCapture("01JC8Z4M2P8R1T5V7X9Y3B6D0F", at0832, "Ruïne, coöperatie en 's ochtends één ijsje.", null),
        )
        val reread = NoteDocument.parse(doc.serialize())!!
        assertEquals("Één café, twee ideeën", reread.frontmatter.get("title"))
        assertTrue(reread.serialize().contains("Ruïne, coöperatie en 's ochtends één ijsje.\n"))
    }

    @Test
    fun twoCapturesInTheSameMinuteAreBothKept() {
        val doc = NoteDocument.newArticle(meta())
            .withCapture(NewCapture("01JC8Z4M2P8R1T5V7X9Y3B6D0F", at0832, "Eerste", "083241-6D0F.png"))
            .withCapture(NewCapture("01JC8Z4QAAAAAAAAAAAAAAK4Q2", at0832.plusSeconds(12), "Tweede", "083253-K4Q2.png"))
        val reread = NoteDocument.parse(doc.serialize())!!
        assertEquals(2, reread.captures.size)
        assertEquals(listOf("## 08:32\n", "## 08:32\n"), reread.captures.map { it.lines.first() })
    }

    @Test
    fun capturesEitherSideOfMidnight() {
        val beforeMidnight = OffsetDateTime.parse("2026-11-04T23:58:10+01:00")
        val doc = NoteDocument.newArticle(meta().copy(firstCaptured = beforeMidnight))
            .withCapture(NewCapture("01JC8Z4M2P8R1T5V7X9Y3B6D0F", beforeMidnight, "Voor", null))
            .withCapture(NewCapture("01JC8Z4QAAAAAAAAAAAAAAK4Q2", beforeMidnight.plusMinutes(5), "Na", null))
        assertEquals(listOf("## 23:58\n", "## 2026-11-05 00:03\n"), doc.captures.map { it.lines.first() })
    }

    @Test
    fun aCaptureBlockYouDeletedStaysDeleted() {
        val firstBlock = prdExample.substring(prdExample.indexOf("## 08:32"), prdExample.indexOf("## 09:15"))
        val withoutFirst = prdExample.replace(firstBlock, "")
        val doc = NoteDocument.parse(withoutFirst)!!
        assertEquals(listOf("01JC8ZB1C3E5G7J9K2M4P6R8T0"), doc.captures.map { it.id })
        assertEquals(withoutFirst, doc.serialize())
        val appended = doc.withCapture(NewCapture("01JC9000000000000000000000", at0832.plusHours(3), "Nieuw", null))
        assertEquals("2", appended.frontmatter.get("captures"))
        assertFalse(appended.serialize().contains("01JC8Z4M2P8R1T5V7X9Y3B6D0F"))
    }

    @Test
    fun headingsYouTypedStayInsideTheirCapture() {
        val withHeading = prdExample.replace(
            "Your first note, exactly as typed or dictated.\n",
            "Your first note, exactly as typed or dictated.\n\n## Mijn conclusie\n\nDit klopt niet.\n",
        )
        val doc = NoteDocument.parse(withHeading)!!
        assertEquals(2, doc.captures.size)
        assertTrue(doc.captures[0].lines.contains("## Mijn conclusie\n"))
        assertEquals(withHeading, doc.serialize())
        val appended = doc.withCapture(NewCapture("01JC9000000000000000000000", at0832.plusHours(3), "Nieuw", null))
        assertTrue(appended.serialize().startsWith(withHeading.substringBefore("last_captured")))
        assertTrue(appended.serialize().contains("## Mijn conclusie\n\nDit klopt niet.\n"))
    }

    @Test
    fun windowsLineEndingsAreKept() {
        val crlf = prdExample.replace("\n", "\r\n")
        val doc = NoteDocument.parse(crlf)!!
        assertEquals(crlf, doc.serialize())
        val appended = doc.withCapture(NewCapture("01JC9000000000000000000000", at0832.plusHours(3), "Regel een\nRegel twee", null)).serialize()
        assertFalse(appended.replace("\r\n", "").contains("\n"), "every line ending is CRLF")
        assertTrue(appended.endsWith("\r\n\r\nRegel een\r\nRegel twee\r\n"))
    }

    @Test
    fun obsidianHandEditsRoundTripAndSurviveAnAppend() {
        // What a note looks like after editing in Obsidian: tags as a list, a quoted property you added,
        // text above the first capture, an edited note, and no newline at the very end.
        val handEdited = note(
            "---",
            "id: 01JC8Z3K7Q2M4V9T6B1R5X0H8N",
            "margin_format: 1",
            "title: \"Netcongestie: wat nu?\"",
            "publication: de Volkskrant",
            "source_app: de Volkskrant",
            "source_package: be.persgroep.android.news.mobilevk",
            "url:",
            "author:",
            "published:",
            "first_captured: 2026-11-04T08:32:41+01:00",
            "last_captured: 2026-11-04T08:32:41+01:00",
            "captures: 1",
            "tags:",
            "  - energie",
            "  - lezen",
            "status: \"te bespreken\"",
            "---",
            "",
            "Samenvatting die ik zelf schreef, met **vet** en een [link](https://nos.nl).",
            "",
            "## 08:32",
            "<!-- capture: 01JC8Z4M2P8R1T5V7X9Y3B6D0F at 2026-11-04T08:32:41+01:00 -->",
            "",
            "Mijn aangepaste notitie — met één gedachtestreepje.",
            "",
            "![screenshot](083241-6D0F.png)",
        ).removeSuffix("\n")

        val doc = NoteDocument.parse(handEdited)!!
        assertEquals(handEdited, doc.serialize())
        assertEquals("Netcongestie: wat nu?", doc.frontmatter.get("title"))
        assertEquals(listOf("energie", "lezen"), doc.frontmatter.list("tags"))

        val appended = doc.withCapture(NewCapture("01JC9000000000000000000000", at0832.plusHours(1), "Tweede", null)).serialize()
        val unchangedPart = handEdited.replace("last_captured: 2026-11-04T08:32:41+01:00", "last_captured: 2026-11-04T09:32:41+01:00")
            .replace("captures: 1", "captures: 2")
        assertTrue(appended.startsWith(unchangedPart + "\n\n## 09:32\n"), appended)
    }
}
