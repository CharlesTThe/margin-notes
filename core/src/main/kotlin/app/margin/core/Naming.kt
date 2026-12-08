package app.margin.core

import java.text.Normalizer
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter

/** Folder, note and screenshot names, and capture headings. Names are set once and never changed by Margin. */
object Naming {
    const val MAX_TITLE = 50
    const val MAX_SOURCE = 20

    private val DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    private val HHMM = DateTimeFormatter.ofPattern("HHmm")
    private val HHMMSS = DateTimeFormatter.ofPattern("HHmmss")
    private val HEADING_TIME = DateTimeFormatter.ofPattern("HH:mm")

    /** Lower case, accents removed, anything but a-z and 0-9 becomes a hyphen, cut at a word boundary. */
    fun slug(text: String, maxLength: Int): String {
        val plain = Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        val hyphenated = plain.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
        if (hyphenated.length <= maxLength) return hyphenated
        val cut = hyphenated.substring(0, maxLength)
        val lastHyphen = cut.lastIndexOf('-')
        return (if (lastHyphen > 0) cut.substring(0, lastHyphen) else cut).trim('-')
    }

    /** "2026-11-04 example-com - example-article-title", or the time instead of the title when there is none. */
    fun folderName(firstCaptured: OffsetDateTime, source: String, title: String?): String {
        val sourcePart = slug(source, MAX_SOURCE).ifEmpty { "unknown" }
        val titlePart = slug(title.orEmpty(), MAX_TITLE).ifEmpty { firstCaptured.format(HHMM) }
        return "${firstCaptured.format(DATE)} $sourcePart - $titlePart"
    }

    /** [base], or "[base] 2", "[base] 3"… when a folder of that name (ignoring capitals) is already [taken]. */
    fun uniqueFolder(base: String, taken: Set<String>): String {
        val used = taken.mapTo(HashSet()) { it.lowercase() }
        if (base.lowercase() !in used) return base
        return generateSequence(2) { it + 1 }.map { "$base $it" }.first { it.lowercase() !in used }
    }

    fun noteFileName(folderName: String): String = "$folderName.md"

    /** Time to the second plus the last four characters of the capture id, so two captures practically never share a file (about one in a million for two captures in the same second). */
    fun screenshotName(at: OffsetDateTime, captureId: String): String = "${at.format(HHMMSS)}-${captureId.takeLast(4)}.png"

    /** "## 08:32", or "## 2026-11-05 00:03" when the capture falls on a different date than the article's first. */
    fun heading(at: OffsetDateTime, articleFirstCaptured: OffsetDateTime): String =
        if (at.toLocalDate() == articleFirstCaptured.toLocalDate()) "## ${at.format(HEADING_TIME)}"
        else "## ${at.format(DATE)} ${at.format(HEADING_TIME)}"
}
