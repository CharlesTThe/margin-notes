package app.margin.core

import java.io.IOException
import java.nio.file.DirectoryNotEmptyException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name

/**
 * One thing in Margin's bin: a deleted capture, an article a move left empty, or a capture together with its
 * article's folder when nothing else was left in it. Always a capture, a whole article, or both.
 */
data class BinEntry(
    val id: String,
    val deletedAt: OffsetDateTime,
    val notePath: String,
    val articleTitle: String,
    /** The capture's block as it was in the note; null for an article that a move left empty. */
    val block: CaptureBlock?,
    /** The article's folder went too; its files are in the bin and come back with it. */
    val wholeArticle: Boolean,
)

/**
 * "Deleted is not gone at once" (PRD, Data model): what Margin deletes is kept here, in its private storage on this
 * phone, for [KEEP_DAYS] days. One folder per entry: `entry.properties` (written last, so a half-kept entry is never
 * listed), `block.md`, and `files/` with copies of the screenshots, or of the whole article folder. Every copy is on
 * the storage before an original is deleted.
 */
class Bin(private val dir: Path) {
    init { Files.createDirectories(dir) }

    /** Keeps [block] and copies of [files]; the originals are left where they are. */
    fun keep(notePath: String, articleTitle: String, block: CaptureBlock, files: List<Path>, at: OffsetDateTime): BinEntry {
        val entry = BinEntry(Ulid.generate(), at, notePath, articleTitle, block, wholeArticle = false)
        val kept = Files.createDirectories(filesOf(entry.id))
        files.forEach { Durable.copy(it, kept.resolve(it.name)) }
        Durable.write(home(entry.id).resolve(BLOCK), block.lines.joinToString("").toByteArray(Charsets.UTF_8))
        write(entry)
        return entry
    }

    /** Keeps a whole article folder that a move left empty, and removes it (see [takeFolder]). */
    fun keepFolder(notePath: String, articleTitle: String, folder: Path, at: OffsetDateTime): BinEntry {
        val entry = BinEntry(Ulid.generate(), at, notePath, articleTitle, block = null, wholeArticle = false)
        Files.createDirectories(filesOf(entry.id))
        return takeFolder(entry, folder) // writes entry.properties, as the whole article, only once its files are kept
    }

    /**
     * Copies everything in [folder] into [entry], records the entry as the whole article, then deletes exactly the
     * files it copied, each only if it is still the same. A file that arrived or changed meanwhile (the laptop's sync)
     * stays, and so does the folder with it.
     */
    fun takeFolder(entry: BinEntry, folder: Path): BinEntry {
        val kept = filesOf(entry.id)
        val taken = folder.listDirectoryEntries().filter { Files.isRegularFile(it) }
        taken.forEach { Durable.copy(it, kept.resolve(it.name)) }
        val whole = entry.copy(wholeArticle = true)
        write(whole)
        for (f in taken) if (Files.readAllBytes(f).contentEquals(Files.readAllBytes(kept.resolve(f.name)))) Files.delete(f)
        try {
            Files.delete(folder)
        } catch (e: DirectoryNotEmptyException) {
            // Something new is in it: it stays, and Restore only adds back what is missing.
        }
        return whole
    }

    /** The files kept with entry [id]. */
    fun filesOf(id: String): Path = home(id).resolve(FILES)

    /** Newest first; an entry that cannot be read is left out (see [unreadable]). */
    fun entries(): List<BinEntry> =
        dir.listDirectoryEntries().filter { it.isDirectory() }.mapNotNull { readOrNull(it) }.sortedByDescending { it.deletedAt }

    /** How many entries cannot be read (damaged, or kept only half when the phone stopped Margin). */
    fun unreadable(): Int = dir.listDirectoryEntries().count { it.isDirectory() && readOrNull(it) == null }

    fun remove(id: String) {
        home(id).toFile().deleteRecursively()
    }

    /**
     * Forgets entries deleted more than [KEEP_DAYS] days before [now], and entries that cannot be read whose folder is
     * that old; returns how many.
     */
    fun purge(now: OffsetDateTime): Int {
        val limit = now.minusDays(KEEP_DAYS)
        var n = 0
        for (home in dir.listDirectoryEntries().filter { it.isDirectory() }) {
            val e = readOrNull(home)
            val old = if (e != null) e.deletedAt.isBefore(limit)
                else Files.getLastModifiedTime(home).toInstant().isBefore(limit.toInstant())
            if (old) { home.toFile().deleteRecursively(); n++ }
        }
        return n
    }

    private fun home(id: String): Path {
        require(ID.matches(id)) { "\"$id\" is not an entry of Margin's bin" }
        return dir.resolve(id)
    }

    private fun write(e: BinEntry) {
        val p = java.util.Properties()
        p["deleted"] = Timestamps.format(e.deletedAt)
        p["note"] = e.notePath
        p["title"] = e.articleTitle
        p["whole"] = e.wholeArticle.toString()
        e.block?.let { p["capture"] = it.id; p["at"] = Timestamps.format(it.at) }
        val out = java.io.ByteArrayOutputStream()
        p.store(out, null)
        val temp = home(e.id).resolve(".$ENTRY.tmp")
        Durable.write(temp, out.toByteArray())
        Files.move(temp, home(e.id).resolve(ENTRY), StandardCopyOption.REPLACE_EXISTING)
    }

    /** The entry, or null when it cannot be read: missing or damaged files, a bad time or path. */
    private fun readOrNull(home: Path): BinEntry? = try {
        read(home)
    } catch (e: IOException) {
        null
    } catch (e: DateTimeParseException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }

    private fun read(home: Path): BinEntry {
        val p = java.util.Properties().apply { Files.newInputStream(home.resolve(ENTRY)).use { load(it) } }
        val block = p.getProperty("capture")?.let { id ->
            CaptureBlock(id, OffsetDateTime.parse(p.getProperty("at").orEmpty()), Lines.split(String(Files.readAllBytes(home.resolve(BLOCK)), Charsets.UTF_8)))
        }
        val whole = p.getProperty("whole") == "true"
        val note = p.getProperty("note").orEmpty()
        require(PendingCapture.isSafeNotePath(note)) { "not a note path" }
        require(block != null || whole) { "an entry with nothing to restore" }
        return BinEntry(home.name, OffsetDateTime.parse(p.getProperty("deleted").orEmpty()), note, p.getProperty("title").orEmpty(), block, whole)
    }

    companion object {
        const val KEEP_DAYS = 30L
        private const val ENTRY = "entry.properties"
        private const val BLOCK = "block.md"
        private const val FILES = "files"
        private val ID = Regex("^[0-9A-Za-z]+$")
    }
}
