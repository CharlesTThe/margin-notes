package app.margin.core

import java.time.OffsetDateTime
import kotlin.test.Test
import kotlin.test.assertEquals

class GroupingTest {
    private val vk = "be.persgroep.android.news.mobilevk"
    private val chrome = "com.android.chrome"
    private val t = OffsetDateTime.parse("2026-11-04T08:32:41+01:00")

    @Test
    fun sameUrlJoinsEvenDaysLater() {
        val articles = listOf(ArticleRef("A", "https://nos.nl/artikel/1", chrome, t))
        assertEquals(GroupDecision.Join("A", fillUrl = false), Grouping.decide("https://nos.nl/artikel/1?utm_source=x", chrome, t.plusDays(3), articles))
    }

    @Test
    fun differentUrlAlwaysStartsANewArticle() {
        val articles = listOf(ArticleRef("A", "https://nos.nl/artikel/1", chrome, t))
        assertEquals(GroupDecision.NewArticle, Grouping.decide("https://nos.nl/artikel/2", chrome, t.plusMinutes(2), articles))
    }

    @Test
    fun noUrlSameAppWithinThirtyMinutesJoins() {
        val articles = listOf(ArticleRef("A", null, vk, t))
        assertEquals(GroupDecision.Join("A", fillUrl = false), Grouping.decide(null, vk, t.plusMinutes(30), articles))
    }

    @Test
    fun noUrlAfterThirtyMinutesStartsANewArticle() {
        val articles = listOf(ArticleRef("A", null, vk, t))
        assertEquals(GroupDecision.NewArticle, Grouping.decide(null, vk, t.plusMinutes(31), articles))
    }

    @Test
    fun noUrlOtherAppStartsANewArticle() {
        val articles = listOf(ArticleRef("A", null, vk, t))
        assertEquals(GroupDecision.NewArticle, Grouping.decide(null, "com.linkedin.android", t.plusMinutes(1), articles))
    }

    @Test
    fun joinsTheMostRecentArticleOfThatApp() {
        val articles = listOf(ArticleRef("A", null, vk, t), ArticleRef("B", null, vk, t.plusMinutes(10)))
        assertEquals(GroupDecision.Join("B", fillUrl = false), Grouping.decide(null, vk, t.plusMinutes(15), articles))
    }

    @Test
    fun aLaterUrlFillsTheArticlesEmptyUrl() {
        val articles = listOf(ArticleRef("A", null, vk, t))
        assertEquals(GroupDecision.Join("A", fillUrl = true), Grouping.decide("https://www.volkskrant.nl/a~b1/", vk, t.plusMinutes(5), articles))
    }

    @Test
    fun groupingWorksAcrossMidnight() {
        val beforeMidnight = OffsetDateTime.parse("2026-11-04T23:58:10+01:00")
        val articles = listOf(ArticleRef("A", null, vk, beforeMidnight))
        assertEquals(GroupDecision.Join("A", fillUrl = false), Grouping.decide(null, vk, beforeMidnight.plusMinutes(5), articles))
    }

    @Test
    fun differentSpotsInOneArticleJoinTheSameArticle() {
        val articles = listOf(ArticleRef("A", "https://nos.nl/artikel/1", chrome, t))
        assertEquals(GroupDecision.Join("A", fillUrl = false), Grouping.decide("https://nos.nl/artikel/1#alinea-4", chrome, t.plusHours(2), articles))
    }

    @Test
    fun aFragmentOnlyLinkCountsAsNoUrl() {
        val articles = listOf(ArticleRef("A", null, vk, t))
        assertEquals(GroupDecision.Join("A", fillUrl = false), Grouping.decide("#reacties", vk, t.plusMinutes(3), articles))
    }
}
