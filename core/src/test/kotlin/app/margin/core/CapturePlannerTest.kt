package app.margin.core

import java.time.OffsetDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CapturePlannerTest {
    private val at = OffsetDateTime.parse("2026-11-13T09:32:10+01:00")
    private val vk = "be.persgroep.android.news.mobilevk"
    private val freshId = "01JCNEWNEWNEWNEWNEWNEWNEW0"

    private fun article(id: String, minutesAgo: Long, url: String? = null) = FoundArticle(
        id, "f-$id/f-$id.md", url, "de Volkskrant", vk, at.minusMinutes(minutesAgo + 5), at.minusMinutes(minutesAgo), null, 1, "x",
    )

    private fun suggest(url: String?, library: CapturePlanner.Library) =
        CapturePlanner.suggest(url, vk, at, library) { CapturePlanner.fresh(freshId, at, "volkskrant", null, library) }

    @Test
    fun withNothingYetANewFolderNamedByTime() {
        val t = suggest(null, CapturePlanner.Library(emptyList(), emptyList(), emptySet()))
        assertTrue(t.isNew)
        assertEquals(freshId, t.articleId)
        assertEquals("2026-11-13 volkskrant - 0932/2026-11-13 volkskrant - 0932.md", t.notePath)
    }

    @Test
    fun sameAppWithinHalfAnHourJoins() {
        val recent = article("01JCAAAAAAAAAAAAAAAAAAAAAA", 10)
        val t = suggest(null, CapturePlanner.Library(listOf(recent), emptyList(), setOf(recent.folder)))
        assertEquals(recent.id, t.articleId)
        assertEquals(recent.notePath, t.notePath)
        assertEquals(recent, t.joined)
    }

    @Test
    fun aCaptureStillInTheOutboxCountsAsAnArticle() {
        val waiting = PendingCapture(
            "01JCPPPPPPPPPPPPPPPPPPPPPP", at.minusMinutes(3), "de Volkskrant", vk, null, null, null, "waiting",
            articleId = "01JCWWWWWWWWWWWWWWWWWWWWWW", notePath = "w/w.md",
        )
        val t = suggest(null, CapturePlanner.Library(emptyList(), listOf(waiting), emptySet()))
        assertEquals("01JCWWWWWWWWWWWWWWWWWWWWWW", t.articleId)
        assertEquals("w/w.md", t.notePath)
    }

    @Test
    fun anArticleWithAWaitingCaptureCountsFromThatCapture() {
        // Last written 40 minutes ago, but a capture 5 minutes ago is still in the outbox: within half an hour.
        val old = article("01JCAAAAAAAAAAAAAAAAAAAAAA", 40)
        val waiting = PendingCapture(
            "01JCPPPPPPPPPPPPPPPPPPPPPP", at.minusMinutes(5), "de Volkskrant", vk, null, null, null, "waiting",
            articleId = old.id, notePath = old.notePath,
        )
        assertEquals(old.id, suggest(null, CapturePlanner.Library(listOf(old), listOf(waiting), setOf(old.folder))).articleId)
    }

    @Test
    fun aTakenFolderNameGetsANumberAlsoWhenOnlyTheOutboxHasIt() {
        val base = "2026-11-13 volkskrant - 0932"
        val waiting = PendingCapture(
            "01JCPPPPPPPPPPPPPPPPPPPPPP", at.minusHours(2), "LinkedIn", "com.linkedin.android", null, null, null, "x",
            articleId = "01JCWWWWWWWWWWWWWWWWWWWWWW", notePath = "$base 2/$base 2.md",
        )
        val library = CapturePlanner.Library(emptyList(), listOf(waiting), setOf(base))
        assertEquals("$base 3/$base 3.md", CapturePlanner.fresh(freshId, at, "volkskrant", null, library).notePath)
    }

    @Test
    fun aDifferentLinkStartsANewArticle() {
        val old = article("01JCAAAAAAAAAAAAAAAAAAAAAA", 10, "https://nos.nl/a")
        val t = suggest("https://nos.nl/b", CapturePlanner.Library(listOf(old), emptyList(), setOf(old.folder)))
        assertTrue(t.isNew)
        assertNull(t.joined)
    }
}
