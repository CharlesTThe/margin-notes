package app.margin.core

import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/** Everything Margin knows about the article when it creates its note. */
data class ArticleMeta(
    val id: String,
    val title: String?,
    val publication: String?,
    val sourceApp: String,
    val sourcePackage: String,
    val url: String?,
    val firstCaptured: OffsetDateTime,
)

/** One new capture to add at the end of a note. */
data class NewCapture(
    val id: String,
    val at: OffsetDateTime,
    val text: String,
    val screenshotFile: String?,
    val url: String? = null,
    val title: String? = null,
)

/** A capture found in a note: its id and time from the marker line, and its raw lines, heading included. */
data class CaptureBlock(val id: String, val at: OffsetDateTime, val lines: List<String>) {
    /** The link to the exact spot in the article this capture was made at, if it has one. */
    val spotUrl: String?
        get() = lines.firstNotNullOfOrNull { SPOT_LINE.find(Lines.content(it).trim())?.groupValues?.get(1) }

    companion object {
        const val SPOT_LABEL = "Link to this spot"
        private val SPOT_LINE = Regex("^\\[$SPOT_LABEL]\\((\\S+)\\)$")
    }
}

/**
 * One article note: frontmatter, any text you wrote above the first capture, and the capture blocks.
 * It keeps every line exactly as read, so writing it back unchanged gives the same file.
 */
class NoteDocument private constructor(
    val frontmatter: Frontmatter,
    private val open: String,
    private val close: String,
    val preamble: List<String>,
    val captures: List<CaptureBlock>,
    val newline: String,
) {
    val id: String get() = frontmatter.get("id")!!

    fun serialize(): String = buildString {
        append(open)
        frontmatter.lines.forEach { append(it) }
        append(close)
        preamble.forEach { append(it) }
        captures.forEach { block -> block.lines.forEach { append(it) } }
    }

    /** A copy with the capture added at the end and Margin's own frontmatter fields updated. */
    fun withCapture(capture: NewCapture): NoteDocument {
        val firstCaptured = frontmatter.get("first_captured")?.let(::parseTime) ?: captures.firstOrNull()?.at ?: capture.at
        var fm = frontmatter
            .with("last_captured", Timestamps.format(capture.at))
            .with("captures", captures.size + 1)
        val link = UrlCleaner.parse(capture.url)
        if (fm.get("url").isNullOrEmpty() && link != null) fm = fm.with("url", link.article)
        if (fm.get("title").isNullOrEmpty() && !capture.title.isNullOrBlank()) fm = fm.with("title", capture.title.trim())

        val existing = NoteDocument(fm, open, close, preamble, captures, newline).serialize()
        val text = StringBuilder(existing)
        if (text.isNotEmpty() && !text.endsWith("\n")) text.append(newline)
        if (!text.endsWith(newline + newline)) text.append(newline)

        text.append(Naming.heading(capture.at, firstCaptured)).append(newline)
        text.append("<!-- capture: ${capture.id} at ${Timestamps.format(capture.at)} -->").append(newline)
        val body = capture.text.replace("\r\n", "\n").trim('\n').trimEnd()
        if (body.isNotEmpty()) {
            text.append(newline)
            body.split('\n').forEach { text.append(it).append(newline) }
        }
        if (link?.spot != null) {
            text.append(newline).append("[${CaptureBlock.SPOT_LABEL}](${link.spot})").append(newline)
        }
        if (capture.screenshotFile != null) {
            text.append(newline).append("![screenshot](${capture.screenshotFile})").append(newline)
        }
        return parse(text.toString())!!
    }

    /**
     * Fills `url` and `title` while they are empty; nothing else changes. For a link shared to Margin without a note,
     * so sharing leaves no empty capture heading behind.
     */
    fun withLink(url: String?, title: String?): NoteDocument {
        var fm = frontmatter
        val link = UrlCleaner.parse(url)
        if (fm.get("url").isNullOrEmpty() && link != null) fm = fm.with("url", link.article)
        if (fm.get("title").isNullOrEmpty() && !title.isNullOrBlank()) fm = fm.with("title", title.trim())
        return parse(NoteDocument(fm, open, close, preamble, captures, newline).serialize())!!
    }

    /** The capture with this id, or null. */
    fun capture(captureId: String): CaptureBlock? = captures.firstOrNull { it.id == captureId }

    /**
     * A copy with capture [captureId]'s own text replaced by [text]. Its heading, marker, spot link,
     * screenshots and quote stay, in their order; the new text goes right under the marker, where Margin writes it.
     * Every other capture, and the text above the first one, stays exactly as it was.
     */
    fun withCaptureText(captureId: String, text: String): NoteDocument {
        val i = captures.indexOfFirst { it.id == captureId }
        require(i >= 0) { "no capture $captureId in this note" }
        val body = text.replace("\r\n", "\n").replace('\r', '\n').trim('\n').trimEnd()
            .split('\n').takeUnless { it == listOf("") }.orEmpty()
        require(body.none { CaptureParts.isMarker(it) }) { "a note cannot contain a line that looks like a capture marker" }
        val block = captures[i]
        val parts = CaptureParts.of(block)
        val lines = block.lines.map(Lines::content)
        val markerAt = parts.indexOf(Part.MARKER)
        // Margin's own lines below the marker, in their order, one blank line between groups.
        val rest = mutableListOf<String>()
        for (j in markerAt + 1 until lines.size) {
            when (parts[j]) {
                Part.TEXT -> Unit
                Part.BLANK -> if (rest.isNotEmpty() && rest.last().isNotEmpty()) rest += ""
                else -> rest += lines[j]
            }
        }
        while (rest.lastOrNull()?.isEmpty() == true) rest.removeAt(rest.lastIndex)
        val out = lines.subList(0, markerAt + 1).toMutableList()
        if (body.isNotEmpty()) out += listOf("") + body
        if (rest.isNotEmpty()) out += listOf("") + rest
        if (i < captures.lastIndex) out += "" // the blank line before the next capture's heading
        val blocks = captures.toMutableList()
        blocks[i] = CaptureBlock(block.id, block.at, out.map { it + newline })
        return rebuilt(preamble, blocks, recount = false)
    }

    /**
     * A copy without capture [captureId]; `captures`, `first_captured` and `last_captured` are recounted from the
     * captures left (with none left, the two times keep their old values).
     */
    fun withoutCapture(captureId: String): NoteDocument {
        require(capture(captureId) != null) { "no capture $captureId in this note" }
        return rebuilt(preamble, captures.filter { it.id != captureId }, recount = true)
    }

    /**
     * A copy with [block], taken from another note, placed among the captures by its time (after any at the same time).
     * A heading Margin wrote is written anew for this article; a heading you changed, and its other lines, are kept.
     */
    fun withBlock(block: CaptureBlock): NoteDocument {
        require(capture(block.id) == null) { "capture ${block.id} is already in this note" }
        val first = (captures.map { it.at } + block.at).min()
        val all = block.lines.map(Lines::content)
        val own = all.firstOrNull()?.takeIf { CaptureParts.of(block).firstOrNull() == Part.HEADING }
        val content = (if (own != null) all.drop(1) else all).dropLastWhile { it.isBlank() }
        // A heading Margin wrote is written anew for this article (it may need the date); one you changed is kept.
        val heading = own?.takeUnless { GENERATED_HEADING.matches(it.trim()) } ?: Naming.heading(block.at, first)
        val at = captures.indexOfFirst { it.at.isAfter(block.at) }.let { if (it < 0) captures.size else it }
        val lines = listOf(heading) + content + (if (at < captures.size) listOf("") else emptyList())
        val blocks = captures.toMutableList()
        var pre = preamble
        // Whatever comes before must end with a blank line, so the heading starts a paragraph of its own.
        if (at > 0) blocks[at - 1] = blocks[at - 1].let { CaptureBlock(it.id, it.at, endedByBlank(it.lines)) }
        else pre = endedByBlank(preamble)
        blocks.add(at, CaptureBlock(block.id, block.at, lines.map { it + newline }))
        return rebuilt(pre, blocks, recount = true)
    }

    /** A copy with this frontmatter; nothing else changes. */
    fun withFrontmatter(fm: Frontmatter): NoteDocument =
        parse(NoteDocument(fm, open, close, preamble, captures, newline).serialize())!!

    /** A copy with [lines] (without line endings) as the text above the first capture, ended by a blank line. */
    fun withPreamble(lines: List<String>): NoteDocument {
        val pre = lines.map { it + newline }
        return parse(NoteDocument(frontmatter, open, close, if (captures.isEmpty()) pre else endedByBlank(pre), captures, newline).serialize())!!
    }

    private fun endedByBlank(lines: List<String>): List<String> {
        if (lines.isEmpty()) return listOf(newline)
        val out = lines.toMutableList()
        if (!out.last().endsWith("\n")) out[out.lastIndex] = out.last() + newline
        if (Lines.content(out.last()).isNotBlank()) out += newline
        return out
    }

    private fun rebuilt(preamble: List<String>, blocks: List<CaptureBlock>, recount: Boolean): NoteDocument {
        var fm = frontmatter
        if (recount) {
            fm = fm.with("captures", blocks.size)
            if (blocks.isNotEmpty()) {
                fm = fm.with("first_captured", Timestamps.format(blocks.minOf { it.at }))
                    .with("last_captured", Timestamps.format(blocks.maxOf { it.at }))
            }
        }
        return parse(NoteDocument(fm, open, close, preamble, blocks, newline).serialize())!!
    }

    companion object {
        private val MARKER = Regex("^<!-- capture: (\\S+) at (\\S+) -->$")
        /** A heading as [Naming.heading] writes it: "## 08:32" or "## 2026-11-04 08:32". */
        internal val GENERATED_HEADING = Regex("^## (\\d{4}-\\d{2}-\\d{2} )?\\d{2}:\\d{2}$")

        private fun parseTime(value: String): OffsetDateTime? =
            try { OffsetDateTime.parse(value) } catch (e: DateTimeParseException) { null }

        /** Reads a note; returns null for files that are not Margin notes (no frontmatter or no id). */
        fun parse(text: String): NoteDocument? {
            val lines = Lines.split(text)
            if (lines.isEmpty() || Lines.content(lines[0]).trimEnd() != "---") return null
            val closeIndex = (1 until lines.size).firstOrNull { Lines.content(lines[it]).trimEnd() == "---" } ?: return null
            val newline = Lines.newlineOf(text)
            val frontmatter = Frontmatter(lines.subList(1, closeIndex).toList(), newline)
            if (frontmatter.get("id").isNullOrBlank()) return null

            val body = lines.subList(closeIndex + 1, lines.size)
            val markers = body.indices.mapNotNull { i ->
                MARKER.find(Lines.content(body[i]).trim())?.let { m -> parseTime(m.groupValues[2])?.let { Triple(i, m.groupValues[1], it) } }
            }
            val starts = markers.mapIndexed { n, (i, _, _) ->
                val floor = if (n == 0) 0 else markers[n - 1].first + 1
                if (i - 1 >= floor && Lines.content(body[i - 1]).startsWith("#")) i - 1 else i
            }
            val captures = markers.mapIndexed { n, (_, id, at) ->
                val end = if (n + 1 < starts.size) starts[n + 1] else body.size
                CaptureBlock(id, at, body.subList(starts[n], end).toList())
            }
            val preamble = body.subList(0, starts.firstOrNull() ?: body.size).toList()
            return NoteDocument(frontmatter, lines[0], lines[closeIndex], preamble, captures, newline)
        }

        /** A new note with only its frontmatter; add the first capture with [withCapture]. */
        fun newArticle(meta: ArticleMeta, newline: String = "\n"): NoteDocument {
            fun field(key: String, value: String?) = if (value.isNullOrBlank()) "$key:" else "$key: ${Frontmatter.quote(value.trim())}"
            val fields = listOf(
                field("id", meta.id),
                "${MarginFormat.FRONTMATTER_KEY}: ${MarginFormat.CURRENT_VERSION}",
                field("title", meta.title),
                field("publication", meta.publication),
                field("source_app", meta.sourceApp),
                field("source_package", meta.sourcePackage),
                field("url", UrlCleaner.parse(meta.url)?.article),
                "author:",
                "published:",
                field("first_captured", Timestamps.format(meta.firstCaptured)),
                field("last_captured", Timestamps.format(meta.firstCaptured)),
                "captures: 0",
                "tags: []",
            )
            val text = (listOf("---") + fields + "---").joinToString(newline, postfix = newline)
            return parse(text)!!
        }
    }
}

/** Timestamps as in the PRD: local time to the second, with the UTC offset, such as 2026-11-04T08:32:41+01:00 (a zero offset is written +00:00, never Z). */
object Timestamps {
    private val FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssxxx")
    fun format(at: OffsetDateTime): String = at.format(FORMAT)
}
