package app.margin.core

import java.nio.file.Files
import java.nio.file.Path
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name

/**
 * Finds the copies a sync conflict left in Documents/Margin and merges each into its note.
 * Only copies with Syncthing's conflict name, beside their note, are merged; a note you copied yourself is left alone.
 * A merged-away copy is kept in Margin's private storage ([keep]) for [KEEP_DAYS] days before it is gone.
 */
class ConflictMerger(
    private val root: Path,
    private val keep: Path,
    private val store: NoteStore = FileNoteStore(root),
    private val now: () -> OffsetDateTime = OffsetDateTime::now,
) {
    /** A copy Margin could not merge by itself: [choices] are the parts that changed differently on both sides. */
    data class Open(val notePath: String, val copyPath: String, val choices: List<SyncMerge.Choice>)

    /** [merged]: copies merged and taken away. [problems]: copies left for next time, in plain words. */
    data class Report(val merged: List<String>, val open: List<Open>, val problems: List<String>)

    /** Merges every conflict copy in the folder, or only those in [notePath]'s article folder. */
    fun mergeAll(notePath: String? = null): Report {
        val merged = mutableListOf<String>()
        val open = mutableListOf<Open>()
        val problems = mutableListOf<String>()
        for ((note, copy) in pairs(notePath)) {
            try {
                when (val r = mergeOne(note, copy)) {
                    is Outcome.Merged -> merged += copy
                    is Outcome.Ask -> open += Open(note, copy, r.choices)
                    is Outcome.Later -> problems += r.why
                    Outcome.NotOurs -> Unit
                }
            } catch (e: Exception) {
                problems += "Margin could not merge $copy yet (${e.message ?: e.javaClass.simpleName}); it tries again next time."
            }
        }
        return Report(merged, open, problems)
    }

    /**
     * Settles one choice of an [Open] copy: the chosen side's version of that part is written into the other file, so
     * the next [mergeAll] finds the two equal there. False when either file changed meanwhile; nothing was written then.
     */
    fun choose(open: Open, choice: SyncMerge.Choice, useCopy: Boolean): Boolean {
        val main = store.read(open.notePath) ?: return false
        val copy = store.read(open.copyPath) ?: return false
        val (from, toPath, to) = if (useCopy) Triple(copy, open.notePath, main) else Triple(main, open.copyPath, copy)
        val source = NoteDocument.parse(from.text) ?: return false
        var target = NoteDocument.parse(to.text) ?: return false
        val id = choice.captureId
        if (id == null) {
            target = target.withPreamble(source.preamble.map(Lines::content).dropWhile { it.isBlank() }.dropLastWhile { it.isBlank() })
        } else {
            val block = source.capture(id) ?: return false
            if (target.capture(id) != null) target = target.withoutCapture(id)
            target = target.withBlock(CaptureBlock(block.id, block.at, block.lines.map { Lines.content(it) + target.newline }))
        }
        return store.replace(toPath, target.serialize(), to.version)
    }

    /** Forgets kept copies older than [KEEP_DAYS] days; returns how many. */
    fun purge(): Int {
        if (!keep.isDirectory()) return 0
        val cutoff = now().minusDays(KEEP_DAYS).format(STAMP)
        val old = keep.listDirectoryEntries().filter { it.isRegularFile() && it.name.take(STAMP_LENGTH) < cutoff }
        old.forEach(Files::delete)
        return old.size
    }

    private sealed interface Outcome {
        data object Merged : Outcome
        data class Ask(val choices: List<SyncMerge.Choice>) : Outcome
        data class Later(val why: String) : Outcome
        data object NotOurs : Outcome
    }

    private fun mergeOne(notePath: String, copyPath: String): Outcome {
        val main = store.read(notePath) ?: return Outcome.NotOurs
        val copy = store.read(copyPath) ?: return Outcome.NotOurs
        return when (val r = SyncMerge.merge(main.text, copy.text, base = null)) {
            SyncMerge.Result.NotTheSameNote -> Outcome.NotOurs
            is SyncMerge.Result.Undecided -> Outcome.Ask(r.choices)
            is SyncMerge.Result.Merged -> {
                if (r.text != main.text && !store.replace(notePath, r.text, main.version)) {
                    return Outcome.Later("$notePath changed while Margin merged a sync conflict; it tries again next time.")
                }
                // The copy is kept privately first, and taken away only if it is still exactly what was merged.
                val file = root.resolve(copyPath)
                Files.createDirectories(keep)
                val bytes = Files.readAllBytes(file)
                if (FileNoteStore.fingerprint(bytes) != copy.version) {
                    return Outcome.Later("$copyPath changed while Margin merged it; it tries again next time.")
                }
                Durable.copy(file, keep.resolve("${now().format(STAMP)} ${file.parent.name} ${file.name}"))
                Files.delete(file)
                Outcome.Merged
            }
        }
    }

    /** (note, copy) for every conflict copy whose note is beside it. */
    private fun pairs(notePath: String?): List<Pair<String, String>> {
        val folders = if (notePath != null) listOfNotNull(root.resolve(notePath).parent?.takeIf { it.isDirectory() })
        else root.listDirectoryEntries().filter { it.isDirectory() && !it.name.startsWith(".") && it.name != FeedbackFolder.NAME }
        val out = mutableListOf<Pair<String, String>>()
        for (folder in folders) {
            val files = folder.listDirectoryEntries("*.md").filter { it.isRegularFile() && !it.name.startsWith(".") }
            for (copy in files.filter { SyncMerge.isConflictCopy(it.name) }.sortedBy { it.name }) {
                val note = folder.resolve(SyncMerge.originalName(copy.name))
                if (!note.isRegularFile()) continue
                out += "${folder.name}/${note.name}" to "${folder.name}/${copy.name}"
            }
        }
        return out
    }

    companion object {
        const val KEEP_DAYS = 30L
        private val STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
        private const val STAMP_LENGTH = 15
    }
}
