package app.margin.core

import java.nio.file.AccessDeniedException
import java.nio.file.FileSystemException
import java.nio.file.NoSuchFileException
import java.nio.file.NotDirectoryException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

sealed interface SaveResult {
    data class Saved(val id: String) : SaveResult
    /**
     * Still in the outbox. [reason] is shown on the home screen and in the notification, in plain words; [detail] is
     * the technical message, for Margin's log only.
     */
    data class Waiting(val id: String, val reason: String, val detail: String = "") : SaveResult
}

/**
 * Moves waiting captures from the outbox into the notes folder, oldest first: the screenshot, then the note,
 * then removes it from the outbox. Anything that fails stays in the outbox for the next try.
 */
class CaptureSaver(private val root: Path, private val outbox: Outbox, store: NoteStore = FileNoteStore(root)) {
    private val writer = CaptureWriter(store)

    @Synchronized
    fun flush(): List<SaveResult> = outbox.pending().map { save(it) }

    private fun save(p: PendingCapture): SaveResult = try {
        saveTo(p)
    } catch (e: Exception) {
        if (e !is NoteBelongsToAnotherArticleException && e !is NotAMarginNoteException) {
            waiting(p, e)
        } else {
            // The folder name was taken by a note Margin could not see when the capture was planned (for example with
            // file access off): move this article's waiting captures to where it really is, or to a free folder name.
            val moved = try { replan(p) } catch (e2: Exception) { null }
            if (moved == null) {
                waiting(p, e)
            } else {
                try { saveTo(moved) } catch (e2: Exception) { waiting(moved, e2) }
            }
        }
    }

    /**
     * The note path [p]'s article should use instead: its note wherever it is now (a folder you renamed), otherwise the
     * same folder name with the next free number. Every capture of that article still waiting is rewritten to it.
     */
    private fun replan(p: PendingCapture): PendingCapture? {
        val folder = NotesFolder(root)
        val oldFolder = p.notePath.substringBefore('/')
        val existing = folder.articles().firstOrNull { it.id == p.articleId }?.notePath
        val newPath = existing ?: run {
            val taken = folder.folderNames() + outbox.pending().map { it.notePath.substringBefore('/') } + oldFolder
            val free = Naming.uniqueFolder(oldFolder, taken)
            "$free/${Naming.noteFileName(free)}"
        }
        if (newPath == p.notePath) return null
        outbox.pending().filter { it.articleId == p.articleId && it.notePath == p.notePath }
            .forEach { outbox.put(it.copy(notePath = newPath)) } // the screenshot files stay where they are
        return p.copy(notePath = newPath)
    }

    private fun saveTo(p: PendingCapture): SaveResult {
        val notesRoot = root.toAbsolutePath().normalize()
        val note = notesRoot.resolve(p.notePath).normalize()
        // A second guard: PendingCapture already refuses any path that is not one folder and one note.
        require(note.startsWith(notesRoot)) { "${p.notePath} is outside the notes folder" }
        val newArticle = { NoteDocument.newArticle(ArticleMeta(p.articleId, p.title, p.publication, p.sourceApp, p.sourcePackage, p.url, p.at)) }
        if (p.linkOnly) {
            writer.fillLink(p.notePath, p.url, p.title, newArticle)
        } else {
            // Checked before the screenshot goes in: never put a picture into another article's folder.
            writer.checkOwner(p.notePath, p.articleId)
            Files.createDirectories(note.parent)
            // A screenshot missing from the outbox (it should not be) leaves the note without its image line.
            val shot = p.screenshotFile?.takeIf { name -> copyScreenshot(p.id, note.parent.resolve(name)) }
            writer.append(p.notePath, NewCapture(p.id, p.at, p.text, shot, p.url, p.title), newArticle)
        }
        outbox.remove(p.id)
        return SaveResult.Saved(p.id)
    }

    private fun waiting(p: PendingCapture, e: Exception) =
        SaveResult.Waiting(p.id, reason(p, e), "${e.javaClass.simpleName}: ${e.message}")

    /** In plain words; the file system's own message is often only a path or an error code. */
    private fun reason(p: PendingCapture, e: Exception): String {
        val words = listOfNotNull(e.message, (e as? FileSystemException)?.reason).joinToString(" ")
        return when {
            e is AccessDeniedException -> "Margin may not change files in Documents/Margin; turn on All files access in its setup checklist"
            e is NoteBelongsToAnotherArticleException || e is NotAMarginNoteException -> "\"${p.notePath}\" holds a different note"
            e is NoteChangedTooOftenException -> "the note kept changing while Margin saved, probably the sync app at work"
            e is UnreadableNoteException -> "\"${p.notePath}\" cannot be read safely, so Margin leaves it alone"
            "No space left" in words || "ENOSPC" in words -> "the phone's storage is full"
            e is NotDirectoryException || "Not a directory" in words -> "something that is not a folder is in the way of Documents/Margin"
            e is NoSuchFileException -> "a folder Margin writes into was missing; it makes it again on the next try"
            "Read-only file system" in words || "EROFS" in words -> "the phone's storage cannot be written to right now"
            else -> "Margin hit an unexpected problem while saving (the details are in its log)"
        }
    }

    /** True when the screenshot is in the folder afterwards. Written under a hidden name and moved in whole. */
    private fun copyScreenshot(id: String, target: Path): Boolean {
        if (Files.exists(target)) return true // an earlier attempt got this far
        val source = outbox.screenshotOf(id) ?: return false
        val temp = target.resolveSibling(".${target.fileName}.tmp")
        Durable.write(temp, Files.readAllBytes(source))
        Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE)
        return true
    }
}
