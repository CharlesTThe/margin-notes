package app.margin.capture

import android.app.assist.AssistStructure
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Color
import android.service.voice.VoiceInteractionSession
import android.util.Log
import app.margin.core.Source
import app.margin.core.SourceApps
import kotlin.math.sqrt

/** What Margin knows about the screen you summoned it from. [private] means the app is on the "no screenshot" list. */
data class CaptureContext(
    val sourcePackage: String,
    val source: Source,
    val url: String?,
    val screenText: String?,
    val private: Boolean,
) {
    companion object {
        val NOTHING = CaptureContext("", SourceApps.of("", null, null), null, null, private = false)
    }
}

/**
 * Turns Android's hand-over into a [CaptureContext] and a screenshot ready to save. The assist data and the screenshot
 * arrive separately and in either order (seen on a test phone). The context is kept for the whole summon; the screenshot until a
 * note uses it.
 */
class AssistContextCollector(private val context: Context, private val noScreenshot: Set<String>) {
    var current: CaptureContext = CaptureContext.NOTHING
        private set
    private var shot: Bitmap? = null

    /** True once this app gave a blank screenshot (a secure screen): asking again would only give another blank one. */
    var gaveBlank = false
        private set

    /** Whether Android handed over any screen content or any screenshot in this summon (for the empty-summon check). */
    var anyText = false
        private set
    var anyScreenshot = false
        private set

    /** The screenshot the next note will use; null once a note has used it, and always for an app on the "no screenshot" list. */
    val screenshot: Bitmap? get() = if (current.private) null else shot

    fun reset() {
        current = CaptureContext.NOTHING
        shot = null
        gaveBlank = false
        anyText = false
        anyScreenshot = false
    }

    /**
     * Before Android has said anything: assume the app that shared a link (Share to Margin). The fresh screenshot taken
     * when the first note is sent brings the real context and replaces this.
     */
    fun assume(pkg: String) {
        current = CaptureContext(pkg, SourceApps.of(pkg, label(pkg), null), null, null, pkg in noScreenshot)
    }

    /** Returns true when the context changed. Only the focused app's data counts (seen on a test phone: index 0 or focused). */
    fun onAssist(state: VoiceInteractionSession.AssistState): Boolean {
        if (!(state.index == 0 || state.isFocused)) return false
        val structure = state.assistStructure
        if (structure != null && structure.windowNodeCount > 0) anyText = true
        val pkg = structure?.activityComponent?.packageName
            ?: state.assistData?.getString("android.intent.extra.ASSIST_PACKAGE")
            ?: return false
        if (pkg == context.packageName) return false // Margin's own share screen, still in front: not the article
        val url = state.assistContent?.webUri?.toString()
        val private = pkg in noScreenshot
        current = CaptureContext(pkg, SourceApps.of(pkg, label(pkg), url), url, if (private) null else text(structure), private)
        return true
    }

    /** [statusBarTop] is the status bar's height as the session's window measures it, or 0 when unknown. */
    fun onScreenshot(raw: Bitmap?, statusBarTop: Int) {
        if (raw == null) return
        anyScreenshot = true
        // Screenshots can arrive as hardware bitmaps, which cannot be read pixel by pixel; copy first.
        val bitmap = raw.copy(Bitmap.Config.ARGB_8888, false)
        if (bitmap == null) {
            Log.w(CaptureSession.TAG, "screenshot could not be copied (${raw.config}); this note gets none")
            return
        }
        if (isFlat(bitmap)) {
            gaveBlank = true
            return
        }
        val top = if (statusBarTop > 0) statusBarTop else statusBarHeightFallback()
        shot = if (top in 1 until bitmap.height) Bitmap.createBitmap(bitmap, 0, top, bitmap.width, bitmap.height - top) else bitmap
    }

    /** A note has taken the screenshot; a later note in this summon asks Android for a fresh one. */
    fun screenshotUsed() {
        shot = null
    }

    private fun label(pkg: String): String? = try {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        null // not visible to Margin; SourceApps falls back to the package name
    }

    /** Android's internal dimension; lint calls it unsupported, so it is used only when the window gives no insets. */
    private fun statusBarHeightFallback(): Int {
        val res = Resources.getSystem()
        val id = res.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) res.getDimensionPixelSize(id) else 0
    }

    /** Every window's text, depth-first in tree order. */
    private fun text(structure: AssistStructure?): String? {
        if (structure == null) return null
        val out = StringBuilder()
        for (w in 0 until structure.windowNodeCount) {
            val stack = ArrayDeque<AssistStructure.ViewNode>()
            stack.addLast(structure.getWindowNodeAt(w).rootViewNode)
            while (stack.isNotEmpty()) {
                val node = stack.removeLast()
                node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.append(it).append('\n') }
                for (i in node.childCount - 1 downTo 0) node.getChildAt(i)?.let { stack.addLast(it) }
            }
        }
        return out.toString().ifBlank { null }
    }

    /** One flat colour (a secure app shows black): a near-zero spread of brightness over a sample of pixels. */
    private fun isFlat(bitmap: Bitmap): Boolean {
        var n = 0
        var sum = 0.0
        var sumSq = 0.0
        for (y in 0 until bitmap.height step 8) for (x in 0 until bitmap.width step 8) {
            val c = bitmap.getPixel(x, y)
            val l = 0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)
            n++; sum += l; sumSq += l * l
        }
        if (n == 0) return true
        val mean = sum / n
        return sqrt((sumSq / n - mean * mean).coerceAtLeast(0.0)) < 4.0
    }
}
