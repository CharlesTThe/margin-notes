package app.margin.core

/**
 * Merges two versions of one note that a sync conflict left side by side. [merge] works on
 * text only; writing the result and putting the merged-away copy into the bin is the caller's job.
 *
 * The rule, part by part (a capture, your text above the first capture, a frontmatter field): equal on both sides, keep
 * it; otherwise take the side that differs from [merge]'s `base`, an earlier version both sides started from. When
 * there is no base, or both sides differ from it, captures and your text are asked about (nothing is written), new
 * captures are always kept, and a capture missing on one side comes back rather than being lost.
 *
 * Margin calls it without a base ([ConflictMerger]): Syncthing writes the incoming note and the conflict copy at
 * slightly different moments, so a version Margin recorded in between could be the other side's, and taking "the side
 * that differs from it" would then drop that side's edits. Without a base nothing is ever dropped; Margin asks instead.
 */
object SyncMerge {
    sealed interface Result {
        /** The merged note. [keptFromMain] names frontmatter fields both sides changed, where the main file's value stayed. */
        data class Merged(val text: String, val keptFromMain: List<String> = emptyList()) : Result

        /** Margin cannot decide these by itself; nothing was merged. */
        data class Undecided(val choices: List<Choice>) : Result

        /** The two files are not versions of one Margin note (another id, or not a Margin note at all). */
        data object NotTheSameNote : Result
    }

    /** One part that changed differently on both sides. [captureId] null: your text above the first capture. */
    data class Choice(val captureId: String?, val main: String, val copy: String)

    /** Fields Margin writes itself; they are recounted from the merged captures, never merged. */
    private val OWN = setOf("id", MarginFormat.FRONTMATTER_KEY, "captures", "first_captured", "last_captured")

    /** Syncthing's name for the older version: `<name>.sync-conflict-<date>-<time>-<device>.md`. */
    private val SYNCTHING_COPY = Regex("\\.sync-conflict-\\d{8}-\\d{6}-[A-Za-z0-9]+\\.md$")

    fun isConflictCopy(fileName: String): Boolean = SYNCTHING_COPY.containsMatchIn(fileName)

    /** The note a conflict copy belongs to: `x.sync-conflict-…md` → `x.md`. */
    fun originalName(copyName: String): String = SYNCTHING_COPY.replace(copyName, ".md")

    private enum class Side { MAIN, COPY, BOTH_CHANGED }

    /** Which side's version of one part wins. Null values mean "absent". */
    private fun <T> pick(main: T?, copy: T?, base: T?, hasBase: Boolean): Side = when {
        main == copy -> Side.MAIN
        hasBase && base == main -> Side.COPY
        hasBase && base == copy -> Side.MAIN
        else -> Side.BOTH_CHANGED
    }

    fun merge(main: String, copy: String, base: String?): Result {
        val m = NoteDocument.parse(main) ?: return Result.NotTheSameNote
        val c = NoteDocument.parse(copy)?.takeIf { it.id == m.id } ?: return Result.NotTheSameNote
        val b = base?.let(NoteDocument::parse)?.takeIf { it.id == m.id }
        val hasBase = b != null
        val choices = mutableListOf<Choice>()

        // Your text above the first capture.
        val preM = textOf(m.preamble)
        val preC = textOf(c.preamble)
        val preamble = pick(preM, preC, b?.let { textOf(it.preamble) }, hasBase)
        if (preamble == Side.BOTH_CHANGED) choices += Choice(null, preM.joinToString("\n"), preC.joinToString("\n"))

        // The captures, by id.
        val baseBlocks = b?.captures?.associate { it.id to contentOf(it) } ?: emptyMap()
        val copyBlocks = c.captures.associateBy { it.id }
        val drop = mutableListOf<String>()
        val take = mutableListOf<CaptureBlock>()
        for (block in m.captures) {
            val mine = contentOf(block)
            val other = copyBlocks[block.id]
            val before = baseBlocks[block.id]
            if (other == null) {
                // Missing in the copy: deleted there only if the base proves it existed unchanged; otherwise kept.
                if (before != null && before == mine) drop += block.id
                continue
            }
            when (pick(mine, contentOf(other), before, hasBase && before != null)) {
                Side.MAIN -> Unit
                Side.COPY -> take += other
                Side.BOTH_CHANGED -> choices += Choice(block.id, shown(mine), shown(contentOf(other)))
            }
        }
        val inMain = m.captures.map { it.id }.toSet()
        for (block in c.captures) {
            if (block.id in inMain) continue
            val before = baseBlocks[block.id]
            // Missing in the main file: deleted there only if the base proves it existed unchanged; otherwise added.
            if (before != null && before == contentOf(block)) continue
            take += block
        }
        if (choices.isNotEmpty()) return Result.Undecided(choices)

        var doc = m
        if (preamble == Side.COPY) doc = doc.withPreamble(preC)
        drop.forEach { doc = doc.withoutCapture(it) }
        for (block in take) {
            if (doc.capture(block.id) != null) doc = doc.withoutCapture(block.id)
            doc = doc.withBlock(CaptureBlock(block.id, block.at, block.lines.map { Lines.content(it) + m.newline }))
        }

        // Your frontmatter fields.
        var fm = doc.frontmatter
        val kept = mutableListOf<String>()
        for (key in (m.frontmatter.keys() + c.frontmatter.keys()).distinct()) {
            if (key in OWN) continue
            val em = m.frontmatter.entry(key)
            val ec = c.frontmatter.entry(key)
            when (pick(em, ec, b?.frontmatter?.entry(key), hasBase)) {
                Side.MAIN -> Unit
                Side.COPY -> fm = fm.withEntry(key, ec)
                Side.BOTH_CHANGED -> when {
                    key == "tags" -> fm = fm.withList(key, (m.frontmatter.list(key) + c.frontmatter.list(key)).distinct())
                    em == null -> fm = fm.withEntry(key, ec) // added on one side only: adding is likelier than removing
                    ec == null -> Unit
                    else -> kept += key
                }
            }
        }
        if (fm.lines != doc.frontmatter.lines) doc = doc.withFrontmatter(fm)
        return Result.Merged(doc.serialize(), kept)
    }

    /** Lines without endings, with blank lines at the start and end dropped: what counts when comparing. */
    private fun textOf(lines: List<String>): List<String> =
        lines.map { Lines.content(it).trimEnd() }.dropWhile { it.isEmpty() }.dropLastWhile { it.isEmpty() }

    /** A capture as compared: its lines, without a heading Margin generated (it depends on the article's first capture). */
    private fun contentOf(block: CaptureBlock): List<String> {
        val lines = textOf(block.lines)
        val first = lines.firstOrNull()?.trim()
        return if (first != null && NoteDocument.GENERATED_HEADING.matches(first)) lines.drop(1) else lines
    }

    /** What the choice shows: the capture without its hidden marker. */
    private fun shown(content: List<String>): String =
        content.filterNot { CaptureParts.isMarker(it) }.dropWhile { it.isEmpty() }.joinToString("\n")
}
