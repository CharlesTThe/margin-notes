package app.margin.core

import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter

/** A rectangle on the screen, in pixels: left and top inclusive, right and bottom exclusive. */
data class Bounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val area: Long get() = (right - left).toLong() * (bottom - top).toLong()
    fun contains(x: Int, y: Int) = x in left until right && y in top until bottom
    fun contains(other: Bounds) = other.left >= left && other.top >= top && other.right <= right && other.bottom <= bottom
}

/**
 * One piece of feedback on Margin itself. [component] names the parts the
 * feedback is about, from outside in; empty means the whole screen. [screenshot] is a PNG, or null.
 */
data class FeedbackNote(
    val id: String,
    val at: OffsetDateTime,
    val screen: String,
    val component: List<String>,
    val bounds: Bounds?,
    val text: String,
    val appVersion: String,
    val screenshot: ByteArray?,
)

/**
 * Feedback lives in its own folder inside the notes folder, so the sync app carries it to the laptop, one markdown file
 * per piece with its screenshot beside it. The frontmatter starts with `type: margin-feedback` and has no `id`, so a
 * feedback file is never taken for a Margin note; the overview, the database and grouping skip [NAME] as well.
 */
class FeedbackFolder(root: Path) {
    private val dir = root.resolve(NAME)

    /** Writes the screenshot, then the markdown, each whole or not at all; returns the markdown file. */
    fun save(f: FeedbackNote): Path {
        Files.createDirectories(dir)
        val part = f.component.lastOrNull() ?: WHOLE_SCREEN
        val base = "${f.at.format(STAMP)} - ${Naming.slug(f.screen, 20)} - ${Naming.slug(part, 40).ifEmpty { "part" }}"
        for (n in 1..MAX_NAMES) {
            val name = if (n == 1) base else "$base $n"
            val md = dir.resolve("$name.md")
            val png = dir.resolve("$name.png")
            if (Files.exists(md) || Files.exists(png)) continue
            val shot = f.screenshot
            if (shot != null && !place(png, shot)) continue
            if (place(md, markdown(f, part, shot?.let { png.fileName.toString() }).toByteArray(Charsets.UTF_8))) return md
            if (shot != null) Files.deleteIfExists(png) // the name was taken after all: try the next one
        }
        throw IllegalStateException("no free name for feedback in $dir")
    }

    private fun markdown(f: FeedbackNote, part: String, screenshot: String?): String = buildString {
        append("---\n")
        append("type: margin-feedback\n")
        append("feedback_id: ${f.id}\n")
        append("created: ${Timestamps.format(f.at)}\n")
        append("resolved: false\n")
        append("screen: ${oneLine(f.screen)}\n")
        append("component: ${oneLine(f.component.ifEmpty { listOf(WHOLE_SCREEN) }.joinToString(" › "))}\n")
        f.bounds?.let { append("bounds: ${it.left},${it.top},${it.right},${it.bottom}\n") }
        append("app_version: ${oneLine(f.appVersion)}\n")
        append("---\n\n")
        append("# Feedback: ${oneLine(part)}\n\n")
        append(f.text.replace("\r\n", "\n").trim()).append("\n")
        screenshot?.let { append("\n![screenshot]($it)\n") }
    }

    /** Writes [bytes] under a hidden name and renames it into place; false when [file] appeared meanwhile. */
    private fun place(file: Path, bytes: ByteArray): Boolean {
        val temp = dir.resolve(".${file.fileName}.tmp")
        Durable.write(temp, bytes)
        return try {
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE)
            true
        } catch (e: FileAlreadyExistsException) {
            Files.deleteIfExists(temp)
            false
        }
    }

    private fun oneLine(s: String) = s.replace(Regex("[\\r\\n]+"), " ").trim()

    companion object {
        /** The feedback folder's name inside the notes folder. */
        const val NAME = "_margin-feedback"
        const val WHOLE_SCREEN = "Whole screen"
        private const val MAX_NAMES = 99
        private val STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HHmmss")
    }
}

/** Which named part of a screen a tap means, worked out from where the parts are. */
object ComponentPicker {
    data class Target(val name: String, val bounds: Bounds)

    /** The named parts under the point, smallest first: the first is what was tapped, each next one is "Bigger". */
    fun under(x: Int, y: Int, targets: List<Target>): List<Target> =
        targets.filter { it.bounds.contains(x, y) }.sortedBy { it.bounds.area }

    /** The names of [target] and every named part around it, from outside in. */
    fun path(target: Target, targets: List<Target>): List<String> =
        targets.filter { it == target || (it.bounds.contains(target.bounds) && it.bounds.area > target.bounds.area) }
            .sortedByDescending { it.bounds.area }.map { it.name }
}
