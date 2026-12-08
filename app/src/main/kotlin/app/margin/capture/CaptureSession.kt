package app.margin.capture

import app.margin.brief
import android.content.Context
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.voice.VoiceInteractionSession
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import app.margin.Margin
import app.margin.core.CapturePlanner
import app.margin.core.Naming
import app.margin.core.PendingCapture
import app.margin.core.SaveResult
import app.margin.core.Source
import app.margin.core.SourceApps
import app.margin.core.SummonCheck
import app.margin.core.SummonReport
import app.margin.core.Target
import app.margin.core.Ulid
import app.margin.setup.PhoneChecks
import app.margin.waiting.reportWaiting
import java.io.ByteArrayOutputStream
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * One summon: Android's context in, captures out to the outbox, then into the notes folder on Margin's background thread.
 *
 * Every note gets a screenshot: the first uses the one taken at the summon; each later note in the
 * same summon asks Android for a fresh one, hiding the bar and keyboard for that moment (seen on a test phone: otherwise they are in it).
 * The phone's back button saves any unsent text and closes.
 */
class CaptureSession(context: Context) : VoiceInteractionSession(context) {
    private val margin = Margin.get(context)
    private val main = Handler(Looper.getMainLooper())
    private val collector = AssistContextCollector(context, margin.noScreenshot)
    private val keyboard = context.getSystemService(InputMethodManager::class.java)
    private lateinit var ui: CaptureBar

    private var shownAt = 0L

    /** The notes folder and outbox as read at the summon, plus the notes sent since. Read on Margin's background thread only. */
    private var library: CapturePlanner.Library? = null
    private var freshId = Ulid.generate()
    private var wantsNew = false

    /**
     * After the first note (or saved link) in this summon, every further note joins the same article, until a long press
     * on send starts a new one.
     */
    private var pinned: Target? = null

    /** Screenshots are taken in only while one is wanted: at the summon, and while a fresh one is being fetched. */
    private var acceptingShots = true

    /** A note waiting for its fresh screenshot, whether to close once it is saved, and the timer that gives up waiting. */
    private var waitingText: String? = null
    private var closeAfterWaiting = false
    private var giveUpWaiting: Runnable? = null

    /** Asking for a fresh screenshot makes Android show this session again; until then that show is not a new summon. */
    private var refetchShowUntil = 0L
    private var refetch: Runnable? = null

    /** Counts summons and long presses, so a save planned late never pins an article over a newer choice. */
    private var summon = 0
    private var newArticleTurn = 0

    /** What decides a note's article, taken when the note is sent (planning may run a moment later). */
    private data class PlanInput(
        val url: String?, val sourcePackage: String, val folderName: String, val title: String?,
        val wantsNew: Boolean, val freshId: String, val pinned: Target?,
    )

    /** The assistant's screen switch is off, read at the summon; the empty field then says so. */
    private var screenOff = false

    /** True between a summon and its closing; a keyboard closing after that is not a "done". */
    private var showing = false

    /** A link shared to Margin (ShareActivity), and whether it has been saved into the article yet. */
    private var sharedUrl: String? = null
    private var sharedTitle: String? = null
    private var linkSaved = false
    private val url: String? get() = sharedUrl ?: collector.current.url

    /** The source as it goes into the note: for a shared link, the folder and publication follow the link's website. */
    private val source: Source
        get() = collector.current.let { ctx -> if (sharedUrl != null) SourceApps.of(ctx.sourcePackage, ctx.source.app, sharedUrl) else ctx.source }

    override fun onCreateContentView(): View {
        ui = CaptureBar(context, onSend = { send(close = false) }, onNewArticle = ::startNewArticle, onKeyboardClosed = { if (showing) send(close = true) })
        return ui.root
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        // Asking for a fresh screenshot makes Android show this session again (seen on a test phone);
        // that must not reset the note or the article this summon is adding to.
        if (SystemClock.elapsedRealtime() < refetchShowUntil) {
            refetchShowUntil = 0
            return
        }
        showing = true
        summon++
        acceptingShots = true
        shownAt = SystemClock.elapsedRealtime()
        collector.reset()
        library = null
        freshId = Ulid.generate()
        wantsNew = false
        pinned = null
        sharedUrl = args?.getString(ARG_SHARED_URL)
        sharedTitle = args?.getString(ARG_SHARED_TITLE)
        args?.getString(ARG_SHARED_FROM)?.let { collector.assume(it) }
        linkSaved = false
        ui.note.text.clear()
        // A note that could not even be kept on the phone after its bar closed comes back here.
        margin.takeUnsent()?.let {
            ui.note.setText(it)
            Toast.makeText(context, "Margin: a note that could not be saved is back in the field", Toast.LENGTH_LONG).show()
        }
        ui.bar.visibility = View.VISIBLE
        // ADJUST_RESIZE makes Android report the keyboard's height to the bar (CaptureBar lifts itself by it).
        window.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        ui.note.requestFocus()
        screenOff = PhoneChecks.screenContentOff(context)
        showHint()
        margin.io.execute {
            try {
                // A summon is also a retry for anything still waiting.
                reportWaiting(context, margin.saver.flush().filterIsInstance<SaveResult.Waiting>())
            } catch (e: Exception) {
                Log.w(TAG, "retry of waiting notes failed: ${e.brief()}")
            }
            val lib = readLibrary()
            main.post { library = lib; showHint() }
        }
    }

    override fun onHandleAssist(state: AssistState) {
        if (collector.onAssist(state)) showHint()
    }

    override fun onHandleScreenshot(screenshot: Bitmap?) {
        if (!acceptingShots) return // after a note has used a screenshot, a late second copy (Android sends two) is ignored
        val statusBarTop = ui.root.rootWindowInsets?.getInsets(WindowInsets.Type.statusBars())?.top ?: 0
        collector.onScreenshot(screenshot, statusBarTop)
        if (waitingText != null) saveWaiting()
    }

    /** Back: save what is typed, then close. */
    override fun onBackPressed() {
        send(close = true)
    }

    /** Leaving another way (home button, switching apps): keep what was typed, and a shared link. */
    override fun onHide() {
        if (showing) {
            // Catches the screen switches being off even when Margin cannot read them.
            val report = SummonReport(
                shared = sharedUrl != null,
                openMillis = SystemClock.elapsedRealtime() - shownAt,
                gotText = collector.anyText,
                gotScreenshot = collector.anyScreenshot,
            )
            SummonCheck.cameEmpty(report)?.let { margin.setup.lastSummonEmpty = it }
        }
        showing = false
        cancelRefetch()
        if (waitingText != null) {
            closeAfterWaiting = true
            saveWaiting() // without the fresh screenshot that has not come
        }
        val text = if (::ui.isInitialized) ui.note.text.toString().trim() else ""
        if (text.isNotEmpty()) {
            ui.note.text.clear()
            saveNow(text, collector.screenshot)
        } else if (sharedUrl != null && !linkSaved) {
            saveLink()
        }
        super.onHide()
    }

    /** Only the bar takes touches; the article behind it keeps scrolling (seen on a test phone). */
    override fun onComputeInsets(outInsets: Insets) {
        super.onComputeInsets(outInsets)
        if (!::ui.isInitialized || ui.bar.height == 0) return
        val loc = IntArray(2)
        ui.bar.getLocationInWindow(loc)
        outInsets.contentInsets.top = loc[1]
        outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_REGION
        outInsets.touchableRegion.set(loc[0], loc[1], loc[0] + ui.bar.width, loc[1] + ui.bar.height)
    }

    private fun send(close: Boolean) {
        if (waitingText != null) return // still fetching the previous note's screenshot
        val text = ui.note.text.toString().trim()
        if (text.isEmpty()) {
            if (close) {
                if (sharedUrl != null && !linkSaved) saveLink()
                finish()
            }
            return
        }
        ui.note.text.clear()
        val service = MarginAssistantService.instance
        // Save at once when the summon's screenshot is still unused, when this app gets none (on the "no screenshot"
        // list, or its screen is secure and came back blank), or when Margin cannot ask for a fresh one.
        if (collector.screenshot != null || collector.current.private || collector.gaveBlank || service == null) {
            saveNow(text, collector.screenshot)
            if (close) finish()
            return
        }
        // No usable screenshot (a later note, or the summon's has not arrived): fetch a fresh one of the article as it
        // is now, without the bar and keyboard in it.
        waitingText = text
        closeAfterWaiting = close
        acceptingShots = true
        refetchShowUntil = SystemClock.elapsedRealtime() + 5000
        ui.hideKeyboardQuietly()
        ui.bar.visibility = View.INVISIBLE
        refetch = Runnable {
            refetch = null
            if (showing && waitingText != null) {
                service.showSession(Bundle(), SHOW_WITH_ASSIST or SHOW_WITH_SCREENSHOT or SHOW_WITH_ASSIST_STRUCTURE_SCREEN_CONTENT)
            }
        }.also { main.postDelayed(it, 300) } // let the keyboard slide away first
        // Never lose the note or leave the bar hidden if no screenshot comes.
        giveUpWaiting = Runnable { saveWaiting() }.also { main.postDelayed(it, 3000) }
    }

    private fun saveWaiting() {
        giveUpWaiting?.let { main.removeCallbacks(it) }
        giveUpWaiting = null
        val text = waitingText ?: return
        waitingText = null
        if (collector.screenshot == null) Log.w(TAG, "no fresh screenshot came; this note is saved without one")
        saveNow(text, collector.screenshot)
        if (closeAfterWaiting) {
            if (showing) finish()
            return
        }
        ui.bar.visibility = View.VISIBLE
        ui.note.requestFocus()
        keyboard.showSoftInput(ui.note, 0)
    }

    /** Drops a fresh-screenshot request not yet sent, so Margin never reappears after you left. */
    private fun cancelRefetch() {
        refetch?.let { main.removeCallbacks(it) }
        refetch = null
        refetchShowUntil = 0
    }

    private fun startNewArticle() {
        newArticleTurn++
        wantsNew = true
        pinned = null
        freshId = Ulid.generate()
        ui.bar.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        showHint()
    }

    private fun planInput() = PlanInput(url, collector.current.sourcePackage, source.folderName, sharedTitle, wantsNew, freshId, pinned)

    private fun plan(at: OffsetDateTime, lib: CapturePlanner.Library, input: PlanInput = planInput()): Target {
        input.pinned?.let { return it }
        val fresh = { CapturePlanner.fresh(input.freshId, at, input.folderName, input.title, lib) }
        return if (input.wantsNew) fresh() else CapturePlanner.suggest(input.url, input.sourcePackage, at, lib, fresh)
    }

    /** Where the note will go, in the empty field. */
    private fun showHint() {
        val ctx = collector.current
        val app = if (ctx.sourcePackage.isEmpty()) "…" else ctx.source.app
        val joined = library?.let { plan(OffsetDateTime.now(), it).joined }
        ui.showHint(when {
            screenOff && sharedUrl == null -> "Screen content is off · open Margin"
            sharedUrl != null && pinned == null && joined != null -> "Link → ${joined.firstCaptured.format(HHMM)} " + (joined.lastNote?.let { "“${it.take(24)}”" } ?: "· $app")
            sharedUrl != null && pinned == null -> "Link → new article · $app"
            pinned != null -> "Another note · $app"
            wantsNew -> "New article · $app"
            joined != null -> "Add to ${joined.firstCaptured.format(HHMM)} · $app"
            else -> "Note · $app"
        })
    }

    /** A shared link without a note: it fills the article's url and title and adds no note. */
    private fun saveLink() = saveNow("", null, linkOnly = true)

    /**
     * Plans the article and hands the note to Margin's background thread: outbox first, then the notes folder.
     * Runs at once when the folder has been read; otherwise right after it has (never read on this thread).
     */
    private fun saveNow(text: String, bitmap: Bitmap?, linkOnly: Boolean = false) {
        val ctx = collector.current
        val src = source
        val shared = sharedUrl
        val title = sharedTitle
        val input = planInput()
        val mySummon = summon
        val myTurn = newArticleTurn
        collector.screenshotUsed() // a next note asks for a fresh one
        acceptingShots = false
        if (shared != null) linkSaved = true
        withLibrary { lib ->
            val at = OffsetDateTime.now().truncatedTo(ChronoUnit.SECONDS)
            // Planned with what held when the note was sent, even if a new summon or a long press came in between.
            val t = plan(at, lib, if (mySummon == summon && myTurn == newArticleTurn) planInput() else input)
            val id = Ulid.generate()
            val capture = PendingCapture(
                id, at, ctx.source.app, ctx.sourcePackage, shared ?: ctx.url, title,
                bitmap?.let { Naming.screenshotName(at, id) }, text,
                articleId = t.articleId, notePath = t.notePath, publication = src.publication, linkOnly = linkOnly,
            )
            Log.i(TAG, "capture saved ${SystemClock.elapsedRealtime() - shownAt} ms after the summon; ${ctx.sourcePackage}")
            // Set before the capture reaches the outbox, so a quick next note joins this one; the library learns about it
            // too, so a new article started next gets a different folder name. The single background thread writes in order.
            if (mySummon == summon) {
                if (myTurn == newArticleTurn) pinned = t
                library = lib.copy(pending = lib.pending + capture)
            }
            val screenText = ctx.screenText
            margin.io.execute { store(capture, bitmap, screenText, text) }
        }
    }

    /** On Margin's background thread. A note that cannot even be kept on the phone comes back to the field. */
    private fun store(capture: PendingCapture, bitmap: Bitmap?, screenText: String?, text: String) {
        val png = try {
            bitmap?.let { b -> ByteArrayOutputStream().takeIf { b.compress(Bitmap.CompressFormat.PNG, 100, it) }?.toByteArray() }
                .also { if (bitmap != null && it == null) Log.w(TAG, "screenshot could not be turned into a PNG; note saved without it") }
        } catch (e: Throwable) {
            Log.w(TAG, "screenshot could not be turned into a PNG; note saved without it: ${e.brief()}")
            null
        }
        try {
            margin.outbox.put(if (png == null) capture.copy(screenshotFile = null) else capture, png)
        } catch (e: Throwable) {
            Log.e(TAG, "note could not be kept on the phone: ${e.brief()}")
            val why = if (e.message.orEmpty().contains("No space left", ignoreCase = true)) "the phone's storage is full" else (e.message ?: e.javaClass.simpleName)
            main.post {
                // The text is never dropped: back into the field, or kept until the next summon if the bar has closed.
                if (text.isNotEmpty()) {
                    if (showing) ui.note.setText(listOf(ui.note.text.toString().trim(), text).filter { it.isNotEmpty() }.joinToString("\n"))
                    else margin.keepUnsent(text)
                }
                Toast.makeText(context, "Margin: note not saved ($why)", Toast.LENGTH_LONG).show()
            }
            return
        }
        try {
            screenText?.let { margin.keepScreenText(capture.id, it) }
        } catch (e: Exception) {
            Log.w(TAG, "screen text not kept: ${e.brief()}")
        }
        val results = try {
            margin.saver.flush()
        } catch (e: Exception) {
            Log.w(TAG, "notes folder not reached: ${e.brief()}")
            null
        }
        val waiting = results?.none { it is SaveResult.Saved && it.id == capture.id } ?: true
        // The notification and background retries.
        reportWaiting(context, results?.filterIsInstance<SaveResult.Waiting>()
            ?: listOf(SaveResult.Waiting(capture.id, "the notes folder could not be reached")))
        main.post {
            if (!showing) return@post
            ui.showHint(if (waiting) "Saved on phone · not in your folder yet" else "Saved ✓")
            main.postDelayed(::showHint, if (waiting) 2500 else 1500)
        }
        // After the hint, so "Saved ✓" is not held up: the overview then shows this note at once.
        try {
            margin.index.rescan()
        } catch (e: Exception) {
            Log.w(TAG, "database not updated: ${e.brief()}")
        }
    }

    /** Runs [block] on this thread with the library, reading it on Margin's background thread first if needed. */
    private fun withLibrary(block: (CapturePlanner.Library) -> Unit) {
        library?.let { return block(it) }
        margin.io.execute {
            val lib = readLibrary()
            main.post { block(library ?: lib.also { library = it }) }
        }
    }

    /** On Margin's background thread. An unreadable folder counts as empty here; the note still reaches the outbox. */
    private fun readLibrary(): CapturePlanner.Library = try {
        margin.library()
    } catch (e: Exception) {
        Log.w(TAG, "notes folder could not be read: ${e.brief()}")
        CapturePlanner.Library(emptyList(), emptyList(), emptySet())
    }

    companion object {
        const val TAG = "Margin"
        /** Set by ShareActivity when a link was shared to Margin. */
        const val ARG_SHARED_URL = "app.margin.SHARED_URL"
        const val ARG_SHARED_TITLE = "app.margin.SHARED_TITLE"
        const val ARG_SHARED_FROM = "app.margin.SHARED_FROM"
        private val HHMM = DateTimeFormatter.ofPattern("HH:mm")
    }
}
