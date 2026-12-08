package app.margin.core

/** One article in the overview. [otherCopies] are further note files with the same id, left by a sync conflict. */
data class OverviewItem(val article: ArticleView, val otherCopies: List<String>)

object Overview {
    /**
     * Newest first. Copies of one article become one item, the most recently captured copy in front, by path when
     * the times are equal; a sync conflict copy never goes in front of its note, since it
     * is merged into that note.
     */
    fun of(articles: List<ArticleView>): List<OverviewItem> =
        articles.groupBy { it.id }.values.map { copies ->
            val sorted = copies.sortedWith(
                compareBy<ArticleView> { SyncMerge.isConflictCopy(it.notePath.substringAfterLast('/')) }
                    .thenByDescending { it.lastCaptured }.thenBy { it.notePath },
            )
            OverviewItem(sorted.first(), sorted.drop(1).map { it.notePath })
        }.sortedByDescending { it.article.lastCaptured }
}
