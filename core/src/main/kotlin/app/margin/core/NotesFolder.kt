package app.margin.core

import java.nio.file.Files
import java.nio.file.Path
import java.time.OffsetDateTime
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name

/** An article note found in the notes folder (or, through [CapturePlanner], one still waiting in the outbox). */
data class FoundArticle(
    val id: String,
    val notePath: String,
    val url: String?,
    val sourceApp: String,
    val sourcePackage: String,
    val firstCaptured: OffsetDateTime,
    val lastCaptured: OffsetDateTime,
    val lastScreenshot: String?,
    val captureCount: Int,
    val lastNote: String?,
) {
    val folder: String get() = notePath.substringBefore('/')
    fun ref() = ArticleRef(id, url, sourcePackage, lastCaptured)
}

/**
 * Reads `Documents/Margin`: one level of folders, each with its note. Files that are not Margin notes are the user's
 * and are skipped; a folder Margin cannot read (no file access yet) simply shows no articles.
 */
class NotesFolder(private val root: Path) {
    fun folderNames(): Set<String> = try {
        if (!root.isDirectory()) emptySet() else root.listDirectoryEntries().filter { it.isDirectory() }.mapTo(HashSet()) { it.name }
    } catch (e: Exception) {
        emptySet()
    }

    /** Newest first, by latest capture. */
    fun articles(): List<FoundArticle> =
        folderNames().filter { it != FeedbackFolder.NAME }.flatMap { folder -> notesIn(folder) }.sortedByDescending { it.lastCaptured }

    private fun notesIn(folder: String): List<FoundArticle> = try {
        root.resolve(folder).listDirectoryEntries("*.md")
            .filter { it.isRegularFile() && !it.name.startsWith(".") }
            .mapNotNull { read(folder, it) }
    } catch (e: Exception) {
        emptyList()
    }

    private fun read(folder: String, file: Path): FoundArticle? {
        val doc = try { NoteDocument.parse(String(Files.readAllBytes(file), Charsets.UTF_8)) } catch (e: Exception) { null } ?: return null
        val fm = doc.frontmatter
        val first = parseTime(fm.get("first_captured")) ?: doc.captures.minOfOrNull { it.at } ?: return null
        val last = doc.captures.maxOfOrNull { it.at } ?: parseTime(fm.get("last_captured")) ?: first
        val lastBlock = doc.captures.maxByOrNull { it.at }
        return FoundArticle(
            id = doc.id,
            notePath = "$folder/${file.name}",
            url = fm.get("url")?.takeIf { it.isNotBlank() },
            sourceApp = fm.get("source_app").orEmpty(),
            sourcePackage = fm.get("source_package").orEmpty(),
            firstCaptured = first,
            lastCaptured = last,
            lastScreenshot = lastBlock?.lines?.firstNotNullOfOrNull { IMAGE.find(Lines.content(it).trim())?.groupValues?.get(1) },
            captureCount = doc.captures.size,
            lastNote = lastBlock?.lines?.map { Lines.content(it).trim() }?.firstOrNull { isNoteLine(it) },
        )
    }

    private fun isNoteLine(line: String) = line.isNotEmpty() && !line.startsWith("#") && !line.startsWith("<!--") &&
        !line.startsWith("!") && !line.startsWith(">") && !line.startsWith("[${CaptureBlock.SPOT_LABEL}]")

    private fun parseTime(value: String?): OffsetDateTime? = try { value?.let { OffsetDateTime.parse(it) } } catch (e: Exception) { null }

    private companion object {
        val IMAGE = Regex("^!\\[[^\\]]*]\\(([^)\\s]+)\\)$")
    }
}
