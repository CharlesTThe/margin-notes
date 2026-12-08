package app.margin.core

import java.io.IOException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.time.OffsetDateTime
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name

/** A capture as kept in Margin's private storage until it has reached the notes folder. Times are kept to the second. */
data class PendingCapture(
    val id: String,
    val at: OffsetDateTime,
    val sourceApp: String,
    val sourcePackage: String,
    val url: String?,
    val title: String?,
    val screenshotFile: String?,
    val text: String,
    /** The article chosen when the note was sent: its permanent id and its note's path inside the notes folder ("folder/note.md"). */
    val articleId: String,
    val notePath: String,
    /** The publisher, for the article's `publication` field when this capture creates the note. */
    val publication: String? = null,
    /** A link shared to Margin without a note: it only fills the article's `url` and `title` (CaptureWriter.fillLink). */
    val linkOnly: Boolean = false,
) {
    init {
        require(articleId.isNotBlank()) { "no article id" }
        require(isSafeNotePath(notePath)) { "note path \"$notePath\" is not one folder and one .md file" }
        require(!linkOnly || (text.isBlank() && screenshotFile == null)) { "a shared link carries no text or screenshot" }
    }

    companion object {
        /** Exactly "folder/note.md" inside the notes folder: nothing that could point anywhere else. */
        fun isSafeNotePath(path: String): Boolean {
            val parts = path.split('/')
            return parts.size == 2 && parts.all { it.isNotBlank() && it != "." && it != ".." } &&
                '\\' !in path && ':' !in path && parts[1].endsWith(".md")
        }
    }
}

/**
 * "Saved on the phone first": a note goes here, in private storage, before anything touches the notes folder.
 * It is removed only after the note has been written, so a failed write (access revoked, folder moved, storage full) loses nothing.
 */
class Outbox(private val dir: Path) {
    init { Files.createDirectories(dir) }

    fun put(capture: PendingCapture, screenshotPng: ByteArray? = null) {
        // The screenshot first, so a capture file never points at a screenshot that is not there yet.
        if (screenshotPng != null) {
            val tempPng = dir.resolve(".${capture.id}.png.tmp")
            Durable.write(tempPng, screenshotPng)
            Files.move(tempPng, dir.resolve("${capture.id}.png"), StandardCopyOption.REPLACE_EXISTING)
        }
        try {
            writeCapture(capture)
        } catch (e: Exception) {
            if (screenshotPng != null) Files.deleteIfExists(dir.resolve("${capture.id}.png")) // no orphan screenshot left behind
            throw e
        }
    }

    private fun writeCapture(capture: PendingCapture) {
        val header = listOf(
            "id" to capture.id,
            "at" to Timestamps.format(capture.at),
            "source_app" to capture.sourceApp,
            "source_package" to capture.sourcePackage,
            "url" to capture.url,
            "title" to capture.title,
            "screenshot" to capture.screenshotFile,
            "article_id" to capture.articleId,
            "note_path" to capture.notePath,
            "publication" to capture.publication,
            "kind" to if (capture.linkOnly) "link" else null,
        ).joinToString("") { (k, v) -> "$k: ${v.orEmpty().replace(Regex("[\r\n]+"), " ")}\n" }
        val temp = dir.resolve(".${capture.id}.tmp")
        Durable.write(temp, (header + "\n" + capture.text).toByteArray(Charsets.UTF_8))
        Files.move(temp, dir.resolve("${capture.id}.capture"), StandardCopyOption.REPLACE_EXISTING)
    }

    /**
     * Waiting captures, oldest first. A file whose content is broken is renamed to `.damaged` and listed by [damaged],
     * so one bad file never blocks the others and is never silently skipped. A file that merely cannot be read right now
     * is left alone and tried again next time.
     */
    fun pending(): List<PendingCapture> {
        val skipped = mutableListOf<String>()
        val found = dir.listDirectoryEntries("*.capture").mapNotNull { file ->
            try {
                read(file)
            } catch (e: NoSuchFileException) {
                null // saved and removed by another thread since the listing
            } catch (e: IOException) {
                skipped += file.name // a passing problem: tried again next time, never set aside for it
                null
            } catch (e: Exception) {
                if (!setAside(file)) skipped += file.name
                null
            }
        }
        unreadable = skipped.sorted()
        return found.sortedWith(compareBy({ it.at }, { it.id }))
    }

    /** Files the last [pending] could not read and left in place; the app shows them, so none is skipped unseen. */
    @Volatile
    var unreadable: List<String> = emptyList()
        private set

    /** False when the file could not be moved; it is then read, and set aside, again next time, and never blocks the others. */
    private fun setAside(file: Path): Boolean = try {
        Files.move(file, file.resolveSibling(file.name.removeSuffix(".capture") + ".damaged"), StandardCopyOption.REPLACE_EXISTING)
        true
    } catch (e: IOException) {
        false
    }

    /** Outbox files that could not be read; the app must show these rather than drop them. */
    fun damaged(): List<String> = dir.listDirectoryEntries("*.damaged").map { it.name }.sorted()

    /** The waiting screenshot of capture [id], or null when it has none. */
    fun screenshotOf(id: String): Path? = dir.resolve("$id.png").takeIf { Files.exists(it) }

    fun remove(id: String) {
        Files.deleteIfExists(dir.resolve("$id.capture"))
        Files.deleteIfExists(dir.resolve("$id.png"))
    }

    private fun read(file: Path): PendingCapture {
        val content = String(Files.readAllBytes(file), Charsets.UTF_8)
        val head = content.substringBefore("\n\n")
        val text = content.substringAfter("\n\n", "")
        val fields = head.lines().associate { it.substringBefore(": ") to it.substringAfter(": ", "") }
        fun opt(key: String) = fields[key]?.takeIf { it.isNotEmpty() }
        return PendingCapture(
            id = fields.getValue("id"),
            at = OffsetDateTime.parse(fields.getValue("at")),
            sourceApp = fields["source_app"].orEmpty(),
            sourcePackage = fields["source_package"].orEmpty(),
            url = opt("url"),
            title = opt("title"),
            screenshotFile = opt("screenshot"),
            text = text,
            articleId = fields.getValue("article_id"),
            notePath = fields.getValue("note_path"),
            publication = opt("publication"),
            linkOnly = fields["kind"] == "link",
        )
    }
}
