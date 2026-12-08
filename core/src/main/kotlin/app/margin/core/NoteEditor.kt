package app.margin.core

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.time.OffsetDateTime
import java.util.Properties
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name

/** How a change asked for in Margin went, in words the article screen can show. */
sealed interface EditResult {
    /**
     * [notePath]: the note the change ended in: the edited or restored note, the move's target, or the note a delete
     * took the capture from. [binEntry]: the bin entry Undo restores, after a delete. [warning]: the change happened,
     * but tidying up after it did not (a screenshot or an empty folder may be left behind).
     */
    data class Done(val notePath: String, val binEntry: String? = null, val warning: String? = null) : EditResult
    /** Nothing was changed, for the reason in [message]. */
    data class Gone(val message: String) : EditResult
}

/** What [NoteEditor.finishInterrupted] did: moves finished, and what it could not do, in words. */
data class MoveRecovery(val finished: Int, val problems: List<String>)

class NoteKeptChangingException(path: String) : RuntimeException("$path kept changing while Margin tried to change it; try again")

/**
 * The changes you ask for in Margin (PRD, Data model: "Only when you ask, in Margin"): a capture's text,
 * deleting a capture, moving a capture to another article. Each note is changed as saving changes it: re-read just
 * before, swapped in only if unchanged since. Nothing leaves a note before it is safe elsewhere: a deleted capture is
 * in the [bin] first, a moved one is seen in its target first. A move is written down in [journal] before it starts,
 * so a move Margin could not finish (the phone stopped it half-way) is finished by [finishInterrupted] at the next
 * open; every step of it can safely run twice.
 */
class NoteEditor(
    private val root: Path,
    private val bin: Bin,
    private val journal: Path,
    private val store: NoteStore = FileNoteStore(root),
    private val now: () -> OffsetDateTime = { OffsetDateTime.now() },
) {
    init { Files.createDirectories(journal) }

    /**
     * Replaces capture [captureId]'s own text with [text]. [original] is the text you started from; when the note no
     * longer has it (the laptop changed it meanwhile), nothing is saved, so a laptop edit is never overwritten.
     */
    fun editText(notePath: String, captureId: String, text: String, original: String? = null): EditResult {
        var outcome: EditResult = EditResult.Gone(NOTE_GONE)
        val exists = update(notePath) { d ->
            outcome = when {
                d.capture(captureId) == null -> EditResult.Gone(NOTE_GONE)
                twice(d, captureId) -> EditResult.Gone(TWICE)
                original != null && textOf(notePath, d, captureId) != original -> EditResult.Gone(CHANGED_ELSEWHERE)
                else -> EditResult.Done(notePath)
            }
            if (outcome is EditResult.Done) d.withCaptureText(captureId, text) else null
        }
        return if (exists) outcome else EditResult.Gone(ARTICLE_GONE)
    }

    /**
     * Keeps the capture and its screenshots in the bin, then takes the capture out of the article, and its screenshots
     * when no note in the folder shows them any more. If that leaves the article empty, its folder goes into the same
     * bin entry. Stops, and keeps nothing, if the laptop changed this capture meanwhile.
     */
    fun delete(notePath: String, captureId: String): EditResult {
        val doc = read(notePath) ?: return EditResult.Gone(ARTICLE_GONE)
        val block = doc.capture(captureId) ?: return EditResult.Gone(NOTE_GONE)
        if (twice(doc, captureId)) return EditResult.Gone(TWICE)
        val folder = folderOf(notePath)
        val shots = localImages(block).filter { Files.isRegularFile(folder.resolve(it)) }
        val entry = bin.keep(notePath, titleOf(notePath, doc), block, shots.map(folder::resolve), now())
        var refused: EditResult.Gone? = null
        val exists = try {
            update(notePath) { d ->
                refused = when (d.capture(captureId)) {
                    null -> EditResult.Gone(NOTE_GONE)
                    block -> null
                    else -> EditResult.Gone(CHANGED_ELSEWHERE) // the bin holds the old version; keep the new one
                }
                if (refused == null) d.withoutCapture(captureId) else null
            }
        } catch (e: Exception) {
            bin.remove(entry.id)
            throw e
        }
        (refused ?: EditResult.Gone(ARTICLE_GONE).takeUnless { exists })?.let { bin.remove(entry.id); return it }
        // The capture is out of the note and in the bin; what follows only tidies up.
        return try {
            removeUnused(notePath, shots)
            EditResult.Done(notePath, (removeIfEmpty(notePath, entry) ?: entry).id)
        } catch (e: Exception) {
            EditResult.Done(notePath, entry.id, "The note was deleted, but Margin could not tidy its folder: ${reason(e)}")
        }
    }

    /**
     * Puts a bin entry back: the article folder if it went, then the capture, in its place by time. The entry leaves
     * the bin only once the note is seen to hold the capture again.
     */
    fun restore(entryId: String): EditResult {
        val e = bin.entries().firstOrNull { it.id == entryId } ?: return EditResult.Gone("This is no longer in Margin's bin.")
        val folder = folderOf(e.notePath)
        val kept = bin.filesOf(e.id)
        if (e.wholeArticle) {
            Files.createDirectories(folder)
            kept.listDirectoryEntries().forEach { f -> folder.resolve(f.name).let { if (Files.notExists(it)) Durable.copy(f, it) } }
        }
        val note = read(e.notePath) ?: return EditResult.Gone(ARTICLE_GONE)
        e.block?.let { block ->
            if (note.capture(block.id) == null) {
                val placed = copyImages(block, kept, folder)
                if (!update(e.notePath) { d -> if (d.capture(block.id) != null) null else d.withBlock(placed) }) {
                    return EditResult.Gone(ARTICLE_GONE)
                }
            }
            if (read(e.notePath)?.capture(block.id) == null) return EditResult.Gone(ARTICLE_GONE)
        }
        bin.remove(e.id)
        return EditResult.Done(e.notePath)
    }

    /** Moves a capture, with its screenshots, into the article whose note is [to]. */
    fun move(from: String, captureId: String, to: String): EditResult {
        require(from != to) { "a capture is already in its own article" }
        val source = read(from) ?: return EditResult.Gone(ARTICLE_GONE)
        val block = source.capture(captureId) ?: return EditResult.Gone(NOTE_GONE)
        if (twice(source, captureId)) return EditResult.Gone(TWICE)
        if (!SAFE_ID.matches(captureId)) return EditResult.Gone("This note's id was changed on the laptop, so Margin cannot move it safely.")
        if (read(to) == null) return EditResult.Gone(TARGET_GONE)
        val record = journal.resolve("$captureId.move")
        val p = Properties().apply {
            this["from"] = from
            this["to"] = to
            this["screenshots"] = localImages(block).joinToString("/")
        }
        val out = java.io.ByteArrayOutputStream().also { p.store(it, null) }
        val temp = journal.resolve(".$captureId.move.tmp")
        Durable.write(temp, out.toByteArray())
        Files.move(temp, record, StandardCopyOption.REPLACE_EXISTING)
        val result = try {
            finishMove(from, captureId, to, localImages(block))
        } catch (e: Exception) {
            // The record stays: the next open finishes the move.
            return EditResult.Gone("Margin could not finish the move now (${reason(e)}); it will finish it the next time it opens.")
        }
        Files.deleteIfExists(record)
        return result
    }

    /**
     * Moves a capture into a new article of its own, named by the capture's time and the app of the article it
     * leaves (whose publication and source it also takes). If the move does not happen, the new article is removed.
     */
    fun moveToNewArticle(from: String, captureId: String): EditResult {
        val source = read(from) ?: return EditResult.Gone(ARTICLE_GONE)
        val block = source.capture(captureId) ?: return EditResult.Gone(NOTE_GONE)
        val fm = source.frontmatter
        val app = fm.get("source_app").orEmpty()
        val taken = root.listDirectoryEntries().filter { it.isDirectory() }.mapTo(HashSet()) { it.name }
        val folder = Naming.uniqueFolder(Naming.folderName(block.at, app, null), taken)
        val path = "$folder/${Naming.noteFileName(folder)}"
        val meta = ArticleMeta(Ulid.generate(), null, fm.get("publication"), app, fm.get("source_package").orEmpty(), null, block.at)
        if (!store.replace(path, NoteDocument.newArticle(meta, source.newline).serialize(), null)) {
            return EditResult.Gone("A folder of that name appeared just now; try again.")
        }
        val result = move(from, captureId, path)
        if (result !is EditResult.Done) removeNewEmpty(path)
        return result
    }

    /**
     * Finishes every move that was interrupted; call when Margin opens. A move whose notes are gone is given up, with
     * the note left where it was; a record that cannot be read is dropped; a move that fails again is kept for the
     * next open. Each is said in [MoveRecovery.problems].
     */
    fun finishInterrupted(): MoveRecovery {
        var finished = 0
        val problems = mutableListOf<String>()
        for (record in journal.listDirectoryEntries("*.move")) {
            val id = record.name.removeSuffix(".move")
            try {
                val p = Properties().apply { Files.newInputStream(record).use { load(it) } }
                val from = p.getProperty("from")
                val to = p.getProperty("to")
                if (from == null || to == null || !SAFE_ID.matches(id) ||
                    !PendingCapture.isSafeNotePath(from) || !PendingCapture.isSafeNotePath(to)
                ) {
                    problems += "A record of an earlier move could not be read, so that move was not finished."
                } else {
                    val shots = p.getProperty("screenshots").orEmpty().split('/').filter { it.isNotEmpty() }
                    when (val r = finishMove(from, id, to, shots)) {
                        is EditResult.Done -> { finished++; r.warning?.let { problems += it } }
                        is EditResult.Gone -> problems += "A move you started earlier was not finished: ${r.message}"
                    }
                }
                Files.deleteIfExists(record)
            } catch (e: Exception) {
                problems += "A move you started earlier could not be finished yet (${reason(e)}); Margin tries again next time."
            }
        }
        journal.listDirectoryEntries(".*.tmp").forEach { Files.deleteIfExists(it) } // records cut short before they counted
        return MoveRecovery(finished, problems)
    }

    private fun finishMove(from: String, captureId: String, to: String, shots: List<String>): EditResult {
        val target = read(to) ?: return EditResult.Gone(TARGET_GONE)
        if (target.capture(captureId) == null) {
            val block = read(from)?.capture(captureId) ?: return EditResult.Gone(NOTE_GONE)
            val placed = copyImages(block, folderOf(from), folderOf(to))
            if (!update(to) { d -> if (d.capture(captureId) != null) null else d.withBlock(placed) }) return EditResult.Gone(TARGET_GONE)
        }
        // Out of the old article only once the target is seen to hold it.
        if (read(to)?.capture(captureId) == null) return EditResult.Gone(TARGET_GONE)
        update(from) { d -> d.capture(captureId)?.let { d.withoutCapture(captureId) } }
        return try {
            removeUnused(from, shots)
            removeIfEmpty(from, null)
            EditResult.Done(to)
        } catch (e: Exception) {
            EditResult.Done(to, warning = "The note was moved, but Margin could not tidy the old article's folder: ${reason(e)}")
        }
    }

    /**
     * An article left with no captures, none of your own text above them, no tags and no other files goes to the bin
     * whole, so no empty folder stays behind. Returns the bin entry it went into, or null if it stayed.
     */
    private fun removeIfEmpty(notePath: String, entry: BinEntry?): BinEntry? {
        val doc = read(notePath) ?: return null
        val folder = folderOf(notePath)
        val onlyTheNote = folder.listDirectoryEntries().map { it.name } == listOf(notePath.substringAfter('/'))
        if (doc.captures.isNotEmpty() || doc.preamble.any { it.isNotBlank() } || doc.frontmatter.list("tags").isNotEmpty() || !onlyTheNote) return null
        return if (entry != null) bin.takeFolder(entry, folder) else bin.keepFolder(notePath, titleOf(notePath, doc), folder, now())
    }

    /** Removes an article [moveToNewArticle] made a moment ago, while it still holds nothing. */
    private fun removeNewEmpty(notePath: String) {
        val folder = folderOf(notePath)
        if (read(notePath)?.captures?.isEmpty() != true) return
        if (folder.listDirectoryEntries().map { it.name } != listOf(notePath.substringAfter('/'))) return
        Files.deleteIfExists(root.resolve(notePath))
        Files.deleteIfExists(folder)
    }

    /** Copies the block's screenshots from [fromDir] to [toDir]; a name already used there by another picture gets "-2", "-3"… */
    private fun copyImages(block: CaptureBlock, fromDir: Path, toDir: Path): CaptureBlock {
        Files.createDirectories(toDir)
        val lines = block.lines.map { line ->
            val name = CaptureParts.localImageOf(line) ?: return@map line
            val src = fromDir.resolve(name)
            if (!Files.isRegularFile(src)) return@map line
            val free = freeName(toDir, name, src)
            if (Files.notExists(toDir.resolve(free))) Durable.copy(src, toDir.resolve(free))
            if (free == name) line else line.replace("($name)", "($free)")
        }
        return CaptureBlock(block.id, block.at, lines)
    }

    private fun freeName(dir: Path, name: String, src: Path): String {
        val base = name.substringBeforeLast('.')
        val ext = name.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
        return (sequenceOf(name) + generateSequence(2) { it + 1 }.map { "$base-$it$ext" })
            .first { val f = dir.resolve(it); Files.notExists(f) || Files.readAllBytes(f).contentEquals(Files.readAllBytes(src)) }
    }

    /**
     * Deletes those of [names] that no note file in the article's folder shows any more: not this note, and not a
     * copy a sync conflict left beside it.
     */
    private fun removeUnused(notePath: String, names: List<String>) {
        val folder = folderOf(notePath)
        val notes = folder.listDirectoryEntries("*.md").map { String(Files.readAllBytes(it), Charsets.UTF_8) }
        names.filter { n -> notes.none { "($n)" in it || "[[$n" in it } }.forEach { Files.deleteIfExists(folder.resolve(it)) }
    }

    private fun localImages(block: CaptureBlock): List<String> = block.lines.mapNotNull(CaptureParts::localImageOf)

    private fun twice(doc: NoteDocument, captureId: String) = doc.captures.count { it.id == captureId } > 1

    private fun textOf(path: String, doc: NoteDocument, captureId: String) =
        ArticleView.of(path, doc)?.captures?.firstOrNull { it.id == captureId }?.text

    private fun folderOf(notePath: String): Path {
        require(PendingCapture.isSafeNotePath(notePath)) { "\"$notePath\" is not one folder and one .md file" }
        return root.resolve(notePath.substringBefore('/'))
    }

    private fun read(path: String): NoteDocument? = store.read(path)?.let { NoteDocument.parse(it.text) }

    private fun titleOf(path: String, doc: NoteDocument) = ArticleView.of(path, doc)?.displayTitle ?: path.substringBefore('/')

    private fun reason(e: Exception) = e.message ?: e.javaClass.simpleName

    /** Re-read, change, swap in only if unchanged since the read; [change] returns null when nothing is to be done. False when the note is gone. */
    private fun update(path: String, change: (NoteDocument) -> NoteDocument?): Boolean {
        repeat(MAX_ATTEMPTS) {
            val stored = store.read(path) ?: return false
            val doc = NoteDocument.parse(stored.text) ?: throw NotAMarginNoteException(path)
            val next = change(doc)?.serialize() ?: return true
            if (next == stored.text || store.replace(path, next, stored.version)) return true
        }
        throw NoteKeptChangingException(path)
    }

    companion object {
        private const val MAX_ATTEMPTS = 5
        /** A capture id Margin can use as a file name: Margin's own ids are ULIDs. */
        private val SAFE_ID = Regex("^[0-9A-Za-z]+$")
        const val NOTE_GONE = "This note is no longer in its article; it may have been changed on the laptop."
        const val ARTICLE_GONE = "This article is no longer in your folder."
        const val TARGET_GONE = "The article you chose is no longer in your folder; the note stayed where it was."
        const val CHANGED_ELSEWHERE = "This note was changed on the laptop since you opened it, so Margin left it as it is. Have a look and try again."
        const val TWICE = "This note is in its article twice (copied in Obsidian?), so Margin leaves it alone. Remove one copy on the laptop."
    }
}
