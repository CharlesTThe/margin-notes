package app.margin.feedback

import app.margin.brief
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.PixelCopy
import android.view.Window
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import app.margin.Margin
import app.margin.core.Bounds
import app.margin.core.ComponentPicker
import app.margin.core.FeedbackFolder
import app.margin.core.FeedbackNote
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.time.OffsetDateTime

private val OUTLINE = Color(0xFFE53935)

/**
 * Feedback on Margin itself: a Feedback button in the top corner of [content];
 * in feedback mode a tap picks the named part under the finger (a drag still scrolls), Bigger steps out to the part
 * around it, Whole screen takes everything. Saved into `Documents/Margin/_margin-feedback/` with a screenshot, taken on
 * Save, that outlines the part.
 */
@Composable
fun FeedbackLayer(screen: String, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val margin = remember { Margin.get(context) }
    val targets = remember { FeedbackTargets() }
    var picking by remember { mutableStateOf(false) }
    var origin by remember { mutableStateOf(Offset.Zero) } // where the screen's content sits in the window
    var chain by remember { mutableStateOf<List<Any>>(emptyList()) } // the tapped part, then the Bigger ones, by key
    var level by remember { mutableIntStateOf(0) }
    var whole by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var capturing by remember { mutableStateOf(false) } // the overlay steps aside while the screenshot is taken
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val density = LocalDensity.current
    val ime = WindowInsets.ime
    fun imeOpen() = ime.getBottom(density) > 0

    fun close() {
        picking = false; chain = emptyList(); level = 0; whole = false; text = ""; saving = false; capturing = false
    }

    /** Saves [note]; [target] and [path] were read at the moment [bitmap] was taken, so the outline matches the picture. */
    fun write(bitmap: Bitmap?, target: ComponentPicker.Target?, path: List<String>) {
        val note = text
        margin.io.execute {
            val said = try {
                val png = bitmap?.let { png(outlined(it, target?.bounds)) }
                FeedbackFolder(margin.root).save(FeedbackNote(newId(), OffsetDateTime.now(), screen, path, target?.bounds, note, version(context), png))
                null
            } catch (e: Exception) {
                Log.e("Margin", "feedback not saved: ${e.brief()}")
                "Feedback not saved: ${e.message ?: e.javaClass.simpleName}"
            }
            Handler(Looper.getMainLooper()).post {
                if (said == null) { Toast.makeText(context, "Feedback saved", Toast.LENGTH_SHORT).show(); close() }
                else { Toast.makeText(context, said, Toast.LENGTH_LONG).show(); saving = false } // your text stays
            }
        }
    }

    fun save() {
        saving = true
        focus.clearFocus()
        keyboard?.hide()
        capturing = true // the screenshot is taken once the keyboard and the overlay are out of the way, below
    }

    // The screenshot shows the screen as you left it, scrolled where you scrolled, without the panel or keyboard; the
    // part's place is read in the same frame as the picture, and the outline is drawn on the copy.
    LaunchedEffect(capturing) {
        if (!capturing) return@LaunchedEffect
        // Wait until the keyboard is gone and the part has stopped moving (up to a second), so picture and outline agree.
        var last: Bounds? = null
        var still = 0
        for (frame in 0 until 60) {
            withFrameNanos { }
            val now = chain.getOrNull(level)?.let { targets[it] }?.bounds
            still = if (now == last) still + 1 else 0
            last = now
            if (!imeOpen() && still >= 3) break
        }
        val target = if (whole) null else chain.getOrNull(level)?.let { targets[it] }
        val path = target?.let { ComponentPicker.path(it, targets.all()) }.orEmpty()
        val window = context.activity()?.window
        if (window == null) { capturing = false; write(null, target, path) }
        else copyWindow(window) { bitmap -> capturing = false; write(bitmap, target, path) }
    }

    CompositionLocalProvider(LocalFeedbackTargets provides targets) {
        Box(Modifier.fillMaxSize()) {
            // In feedback mode a tap picks a part instead of pressing it; a drag still scrolls the screen.
            Box(
                Modifier.fillMaxSize()
                    .onGloballyPositioned { origin = it.positionInWindow() }
                    .then(if (picking && !saving) Modifier.pointerInput(Unit) {
                        tapsOnly { o ->
                            val under = ComponentPicker.under((o.x + origin.x).toInt(), (o.y + origin.y).toInt(), targets.all())
                            chain = targets.keysOf(under)
                            level = 0
                            whole = chain.isEmpty()
                        }
                    } else Modifier),
            ) { content() }
            if (!picking) {
                FilledTonalButton(onClick = { picking = true }, Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(8.dp)) { Text("Feedback") }
                return@Box
            }
            BackHandler(onBack = ::close)
            if (capturing) return@Box
            val chosen = if (whole) null else chain.getOrNull(level)?.let { targets[it] }
            // Only drawn, never touched: taps and drags go through to the screen.
            Canvas(Modifier.fillMaxSize()) {
                drawRect(Color.Black.copy(alpha = 0.10f))
                val b = chosen?.bounds ?: return@Canvas
                drawRect(OUTLINE, Offset(b.left - origin.x, b.top - origin.y), Size((b.right - b.left).toFloat(), (b.bottom - b.top).toFloat()),
                    style = Stroke(width = 3.dp.toPx()))
            }
            Card(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().statusBarsPadding().imePadding().navigationBarsPadding().padding(12.dp)
                    .pointerInput(Unit) { detectTapGestures { } }, // a tap on the panel is not a pick
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        when {
                            whole -> "About: the whole screen"
                            chosen != null -> "About: " + ComponentPicker.path(chosen, targets.all()).joinToString(" › ")
                            else -> "Tap the part you mean, or choose Whole screen."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { level++ }, enabled = !whole && level < chain.size - 1) { Text("Bigger") }
                        TextButton(onClick = { whole = true }, enabled = !whole) { Text("Whole screen") }
                    }
                    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().heightIn(min = 72.dp), placeholder = { Text("What should change?") })
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = ::close) { Text("Cancel") }
                        TextButton(onClick = ::save, enabled = !saving && text.isNotBlank() && (whole || chosen != null)) { Text("Save") }
                    }
                }
            }
        }
    }
}

/**
 * Calls [onTap] for a tap and keeps it from the screen underneath (seen first, then consumed), so nothing is pressed;
 * a finger that moves is a scroll and is left alone.
 */
private suspend fun PointerInputScope.tapsOnly(onTap: (Offset) -> Unit) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    var moved = false
    while (true) {
        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
        if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
        if (!change.pressed) {
            if (!moved) { change.consume(); onTap(down.position) }
            return@awaitEachGesture
        }
    }
}

/** Copies what [window] shows into a bitmap (Android's PixelCopy; no permission for an app's own window); null when that fails. */
private fun copyWindow(window: Window, done: (Bitmap?) -> Unit) {
    val view = window.decorView
    if (view.width <= 0 || view.height <= 0) return done(null)
    val bitmap = createBitmap(view.width, view.height)
    try {
        PixelCopy.request(window, bitmap, { result -> done(bitmap.takeIf { result == PixelCopy.SUCCESS }) }, Handler(Looper.getMainLooper()))
    } catch (e: IllegalArgumentException) {
        Log.w("Margin", "feedback: screenshot not taken: ${e.brief()}")
        done(null)
    }
}

/** A copy of [shot] with [bounds] outlined in red. */
private fun outlined(shot: Bitmap, bounds: Bounds?): Bitmap {
    if (bounds == null) return shot
    val copy = shot.copy(Bitmap.Config.ARGB_8888, true)
    val paint = Paint().apply { color = android.graphics.Color.rgb(0xE5, 0x39, 0x35); style = Paint.Style.STROKE; strokeWidth = 8f }
    Canvas(copy).drawRect(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat(), paint)
    return copy
}

private fun png(bitmap: Bitmap): ByteArray = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()

/** feedback-kit's id form: "c-" and 12 lowercase hex. */
private fun newId(): String = "c-" + ByteArray(6).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

/** Margin's version and when this build was installed, to tell builds apart (the version number itself does not change). */
private fun version(context: Context): String {
    val p = context.packageManager.getPackageInfo(context.packageName, 0)
    return "${p.versionName} (${p.longVersionCode}), installed ${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.ROOT).format(p.lastUpdateTime)}"
}

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}
