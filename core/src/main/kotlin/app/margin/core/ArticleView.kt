package app.margin.core

import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/** One note as the overview shows it: what you wrote, and where you were (spot link, screenshots, quote). */
data class CaptureView(
    val id: String,
    val at: OffsetDateTime,
    val text: String,
    val spotUrl: String?,
    val screenshots: List<String>,
    val quote: String?,
)

/** An article note as the overview shows it. [captures] are oldest first. */
data class ArticleView(
    val id: String,
    val notePath: String,
    val title: String?,
    val publication: String?,
    val sourceApp: String,
    val sourcePackage: String,
    val url: String?,
    val firstCaptured: OffsetDateTime,
    val lastCaptured: OffsetDateTime,
    val tags: List<String>,
    val captures: List<CaptureView>,
) {
    val folder: String get() = notePath.substringBefore('/')

    /** The headline, or "de Volkskrant · 08:32" while the article has none. */
    val displayTitle: String get() = title ?: "${sourceApp.ifEmpty { "Unknown app" }} · ${firstCaptured.format(HHMM)}"

    companion object {
        private val HHMM = DateTimeFormatter.ofPattern("HH:mm")

        /** Null only for a note without any time to place it by. */
        fun of(notePath: String, doc: NoteDocument): ArticleView? {
            val fm = doc.frontmatter
            val captures = doc.captures.map(::capture).sortedBy { it.at }
            // The earlier of the frontmatter and the notes: first_captured can be edited, or notes removed, on the laptop.
            val first = listOfNotNull(time(fm.get("first_captured")), captures.firstOrNull()?.at).minOrNull() ?: return null
            val last = listOfNotNull(captures.lastOrNull()?.at ?: time(fm.get("last_captured")), first).max()
            return ArticleView(
                id = doc.id,
                notePath = notePath,
                title = fm.get("title")?.takeIf { it.isNotBlank() },
                publication = fm.get("publication")?.takeIf { it.isNotBlank() },
                sourceApp = fm.get("source_app").orEmpty(),
                sourcePackage = fm.get("source_package").orEmpty(),
                url = fm.get("url")?.takeIf { it.isNotBlank() },
                firstCaptured = first,
                lastCaptured = last,
                tags = fm.list("tags"),
                captures = captures,
            )
        }

        /**
         * Splits a capture block by [CaptureParts]: its heading and marker are left out; image lines are screenshots
         * (those in the article's own folder only); `>` lines are the quote; the spot link is read by
         * [CaptureBlock.spotUrl]; every other line is yours.
         */
        private fun capture(block: CaptureBlock): CaptureView {
            val text = mutableListOf<String>()
            val shots = mutableListOf<String>()
            val quote = mutableListOf<String>()
            val parts = CaptureParts.of(block)
            block.lines.map { Lines.content(it) }.forEachIndexed { i, raw ->
                when (parts[i]) {
                    Part.HEADING, Part.MARKER, Part.SPOT -> Unit
                    Part.SCREENSHOT -> CaptureParts.localImageOf(raw)?.let { shots += it } // a picture elsewhere is not shown
                    Part.QUOTE -> quote += raw.trim().removePrefix(">").trim()
                    Part.TEXT, Part.BLANK -> text += raw.trimEnd()
                }
            }
            return CaptureView(
                id = block.id,
                at = block.at,
                text = text.dropWhile { it.isBlank() }.dropLastWhile { it.isBlank() }.joinToString("\n"),
                spotUrl = block.spotUrl,
                screenshots = shots,
                quote = quote.joinToString("\n").trim().ifEmpty { null },
            )
        }

        private fun time(value: String?): OffsetDateTime? =
            try { value?.takeIf { it.isNotBlank() }?.let { OffsetDateTime.parse(it) } } catch (e: DateTimeParseException) { null }
    }
}
