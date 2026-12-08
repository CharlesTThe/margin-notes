package app.margin.core

import java.time.Duration
import java.time.OffsetDateTime

/** What grouping needs to know about an existing article. */
data class ArticleRef(val id: String, val url: String?, val sourcePackage: String, val lastCaptured: OffsetDateTime)

sealed interface GroupDecision {
    /** Add to this article; [fillUrl] means the capture brings the URL the article was missing. */
    data class Join(val articleId: String, val fillUrl: Boolean) : GroupDecision
    data object NewArticle : GroupDecision
}

/** Decides which article a new capture belongs to (PRD, Data model: "Captures of the same article stay together"). */
object Grouping {
    val WINDOW: Duration = Duration.ofMinutes(30)

    fun decide(url: String?, sourcePackage: String, at: OffsetDateTime, articles: List<ArticleRef>): GroupDecision {
        // Matching uses the article form of the link: tracking codes and the #… part do not split an article.
        val cleanUrl = UrlCleaner.parse(url)?.article
        if (cleanUrl != null) {
            articles.firstOrNull { UrlCleaner.parse(it.url)?.article == cleanUrl }?.let { return GroupDecision.Join(it.id, fillUrl = false) }
        }
        val recent = articles
            .filter { it.sourcePackage == sourcePackage && !it.lastCaptured.isAfter(at) }
            .filter { Duration.between(it.lastCaptured, at) <= WINDOW }
            .maxByOrNull { it.lastCaptured }
        return when {
            recent == null -> GroupDecision.NewArticle
            cleanUrl == null -> GroupDecision.Join(recent.id, fillUrl = false)
            recent.url.isNullOrBlank() -> GroupDecision.Join(recent.id, fillUrl = true)
            else -> GroupDecision.NewArticle // a different URL always starts a new article
        }
    }
}
