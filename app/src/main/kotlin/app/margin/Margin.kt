package app.margin

import android.content.Context
import android.os.Environment
import app.margin.core.Bin
import app.margin.core.CapturePlanner
import app.margin.core.CaptureSaver
import app.margin.core.ConflictMerger
import app.margin.core.Indexer
import app.margin.core.NoteEditor
import app.margin.core.NotesFolder
import app.margin.core.Outbox
import app.margin.index.SqliteIndexStore
import app.margin.setup.SetupPrefs
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** Everything the home screen and the assistant share. One background thread does all file work, in order. */
class Margin private constructor(app: Context) {
    val root: Path = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS).toPath().resolve("Margin")
    val outbox = Outbox(app.filesDir.toPath().resolve("outbox"))
    val saver = CaptureSaver(root, outbox)
    val folder = NotesFolder(root)
    /** What the setup checklist remembers between opens. */
    val setup = SetupPrefs(app)

    /** Margin's database of your notes, copied from the files. Use on [io]. */
    val index = Indexer(root, SqliteIndexStore(app))

    /** What you deleted in Margin, kept 30 days on this phone. */
    val bin = Bin(app.filesDir.toPath().resolve("bin"))

    /** Merges the copies a sync conflict leaves beside a note. Use on [io]. */
    val merger = ConflictMerger(root, app.filesDir.toPath().resolve("merged"))

    /** Edit, delete and move, asked for on the article screen. Use on [io]. */
    val editor = NoteEditor(root, bin, app.filesDir.toPath().resolve("moves"))

    // Callers catch their own errors. Anything that still escapes stops the app as usual (Android logs it), which is safer
    // than carrying on with a capture half handled.
    val io: ExecutorService = Executors.newSingleThreadExecutor { Thread(it, "margin-io") }
    val noScreenshot: Set<String> = app.resources.getStringArray(R.array.no_screenshot_packages).toSet()
    private val screenText: Path = app.filesDir.toPath().resolve("screentext")

    fun hasFileAccess(): Boolean = Environment.isExternalStorageManager()

    private val unsent = mutableListOf<String>()

    /** A note that could not even be kept on the phone after its bar had closed; the next summon puts it back in the field. */
    @Synchronized
    fun keepUnsent(text: String) {
        unsent += text
    }

    @Synchronized
    fun takeUnsent(): String? = unsent.takeIf { it.isNotEmpty() }?.joinToString("\n")?.also { unsent.clear() }

    /** What grouping needs; call on [io]. */
    fun library() = CapturePlanner.Library(folder.articles(), outbox.pending(), folder.folderNames())

    /** The on-screen text Android handed over, kept privately until text recognition turns it into the quote. */
    fun keepScreenText(captureId: String, text: String) {
        Files.createDirectories(screenText)
        Files.write(screenText.resolve("$captureId.txt"), text.toByteArray(Charsets.UTF_8))
    }

    companion object {
        @Volatile private var instance: Margin? = null

        fun get(context: Context): Margin = instance ?: synchronized(this) {
            instance ?: Margin(context.applicationContext).also { instance = it }
        }
    }
}
