package app.margin.core

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name

/** When a file last changed and how big it is, as the file system reports it. */
data class FileStamp(val modified: Long, val size: Long)

/** A note file the database holds a copy of. [fingerprint] is the SHA-256 of its bytes, as saving uses. */
data class IndexedFile(val path: String, val stamp: FileStamp, val fingerprint: String)

/**
 * Margin's database of your notes: a copy of every note file, in Margin's private storage, only ever copied from the
 * files. The app keeps it in SQLite; tests use [MemoryIndexStore].
 */
interface IndexStore {
    fun files(): List<IndexedFile>
    /** Stores [text] as the copy of [file], replacing any earlier copy. */
    fun put(file: IndexedFile, text: String)
    /** The file's time or size changed but its content did not. */
    fun touch(path: String, stamp: FileStamp)
    fun remove(path: String)
    /** Every stored copy: path → text. */
    fun texts(): Map<String, String>
}

class MemoryIndexStore : IndexStore {
    private val files = LinkedHashMap<String, IndexedFile>()
    private val texts = LinkedHashMap<String, String>()

    @Synchronized override fun files() = files.values.toList()
    @Synchronized override fun put(file: IndexedFile, text: String) {
        files[file.path] = file
        texts[file.path] = text
    }
    @Synchronized override fun touch(path: String, stamp: FileStamp) {
        files[path]?.let { files[path] = it.copy(stamp = stamp) }
    }
    @Synchronized override fun remove(path: String) {
        files.remove(path)
        texts.remove(path)
    }
    @Synchronized override fun texts() = texts.toMap()
}

/**
 * How many note files a rescan read from storage, how many copies it dropped because their file is gone, and what it
 * could not read (a note file, or a folder ending in "/"); those keep their last copy.
 */
data class RescanResult(val read: Int, val removed: Int, val unreadable: List<String> = emptyList())

/**
 * Keeps the database in line with Documents/Margin (PRD, Search: "Keeping it current"). Only files whose time or size
 * changed are read; a file whose content is unchanged is not stored again. A folder Margin cannot read keeps its copies.
 */
class Indexer(private val root: Path, private val store: IndexStore) {
    @Synchronized
    fun rescan(): RescanResult {
        // No folder, or no access: keep what the database has.
        if (!root.isDirectory()) return RescanResult(0, 0, listOf("${root.fileName}/"))
        val (found, unreadable) = scan()
        val known = store.files().associateBy { it.path }
        // "*": the folder itself could not be listed, so nothing can be told apart and every copy is kept.
        val gone = if ("*" in unreadable) emptyList() else known.keys.filter { it !in found && it.substringBefore('/') !in unreadable }
        gone.forEach(store::remove)
        var read = 0
        val skipped = unreadable.map { if (it == "*") "${root.fileName}/" else "$it/" }.toMutableList()
        for ((path, stamp) in found) {
            val k = known[path]
            if (k != null && k.stamp == stamp) continue
            val bytes = try { Files.readAllBytes(root.resolve(path)) } catch (e: Exception) { skipped += path; continue }
            read++
            val fingerprint = FileNoteStore.fingerprint(bytes)
            if (k != null && k.fingerprint == fingerprint) store.touch(path, stamp)
            else store.put(IndexedFile(path, stamp, fingerprint), String(bytes, Charsets.UTF_8))
        }
        return RescanResult(read, gone.size, skipped.sorted())
    }

    /** Every Margin note in the database, newest first; files without a Margin id are left out. */
    fun articles(): List<ArticleView> =
        store.texts().mapNotNull { (path, text) -> NoteDocument.parse(text)?.let { ArticleView.of(path, it) } }
            .sortedByDescending { it.lastCaptured }

    /** Note files in the database that are not Margin notes (no Margin id, or a frontmatter that no longer reads). */
    fun notMarginNotes(): List<String> = store.texts().filter { (_, text) -> NoteDocument.parse(text) == null }.keys.sorted()

    /** Every note file one folder down (hidden files and folders, and the feedback folder, skipped), and the folders that could not be read. */
    private fun scan(): Pair<Map<String, FileStamp>, Set<String>> {
        val found = HashMap<String, FileStamp>()
        val unreadable = HashSet<String>()
        val folders = try {
            root.listDirectoryEntries().filter { it.isDirectory() && !it.name.startsWith(".") && it.name != FeedbackFolder.NAME }
        } catch (e: Exception) {
            return found to setOf("*") // nothing can be told apart; keep everything
        }
        for (folder in folders) {
            val notes = try { folder.listDirectoryEntries("*.md") } catch (e: Exception) { unreadable += folder.name; continue }
            for (note in notes) {
                if (!note.isRegularFile() || note.name.startsWith(".")) continue
                try {
                    found["${folder.name}/${note.name}"] = FileStamp(Files.getLastModifiedTime(note).toMillis(), Files.size(note))
                } catch (e: Exception) {
                    unreadable += folder.name
                }
            }
        }
        return found to unreadable
    }
}
