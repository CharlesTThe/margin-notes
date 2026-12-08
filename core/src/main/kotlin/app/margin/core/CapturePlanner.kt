package app.margin.core

import java.time.OffsetDateTime

/** Where a capture goes: an existing article ([joined]) or a new one, by its id and note path. */
data class Target(val articleId: String, val notePath: String, val joined: FoundArticle?) {
    val isNew: Boolean get() = joined == null
}

/** Applies [Grouping] to what Margin knows: the notes folder plus captures still waiting in the outbox. */
object CapturePlanner {
    /** [takenFolders] are the folder names that exist in the notes folder. */
    data class Library(val articles: List<FoundArticle>, val pending: List<PendingCapture>, val takenFolders: Set<String>)

    fun suggest(url: String?, sourcePackage: String, at: OffsetDateTime, library: Library, fresh: () -> Target): Target {
        val known = known(library)
        return when (val d = Grouping.decide(url, sourcePackage, at, known.map { it.ref() })) {
            is GroupDecision.Join -> known.first { it.id == d.articleId }.let { Target(it.id, it.notePath, it) }
            GroupDecision.NewArticle -> fresh()
        }
    }

    /** A new article: its folder is named by [Naming.folderName] and numbered if that name is taken. */
    fun fresh(articleId: String, at: OffsetDateTime, folderSource: String, title: String?, library: Library): Target {
        val taken = library.takenFolders + library.pending.map { it.notePath.substringBefore('/') }
        val folder = Naming.uniqueFolder(Naming.folderName(at, folderSource, title), taken)
        return Target(articleId, "$folder/${Naming.noteFileName(folder)}", null)
    }

    /** One entry per article id; an article with captures still waiting counts from its latest one. */
    fun known(library: Library): List<FoundArticle> {
        val waiting = library.pending.groupBy { it.articleId }
        val inFolder = library.articles.distinctBy { it.id }.map { a ->
            val latest = waiting[a.id]?.maxOf { it.at }
            if (latest != null && latest.isAfter(a.lastCaptured)) a.copy(lastCaptured = latest) else a
        }
        val ids = inFolder.mapTo(HashSet()) { it.id }
        val onlyWaiting = waiting.filterKeys { it !in ids }.map { (id, captures) ->
            val sorted = captures.sortedBy { it.at }
            FoundArticle(
                id = id,
                notePath = sorted.first().notePath,
                url = sorted.firstNotNullOfOrNull { UrlCleaner.parse(it.url)?.article },
                sourceApp = sorted.first().sourceApp,
                sourcePackage = sorted.first().sourcePackage,
                firstCaptured = sorted.first().at,
                lastCaptured = sorted.last().at,
                lastScreenshot = sorted.lastOrNull { it.screenshotFile != null }?.screenshotFile,
                captureCount = sorted.size,
                lastNote = sorted.last().text.lineSequence().firstOrNull { it.isNotBlank() },
            )
        }
        return inFolder + onlyWaiting
    }
}
