package app.margin.feedback

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import app.margin.core.Bounds
import app.margin.core.ComponentPicker

/** The named parts on the screen right now, and where each is. */
class FeedbackTargets {
    private val shown = mutableStateMapOf<Any, ComponentPicker.Target>()

    fun all(): List<ComponentPicker.Target> = shown.values.toList()

    /** The part [key] stands for, where it is now (it moves as you scroll); null once it is off the screen. */
    operator fun get(key: Any): ComponentPicker.Target? = shown[key]

    /** The keys of [picked], in their order, so a pick can follow its parts as they move. */
    fun keysOf(picked: List<ComponentPicker.Target>): List<Any> =
        picked.mapNotNull { t -> shown.entries.firstOrNull { it.value == t }?.key }

    internal fun put(key: Any, target: ComponentPicker.Target?) {
        if (target == null) shown.remove(key) else shown[key] = target
    }
}

/** Set by [FeedbackLayer]; without one, [feedbackTarget] does nothing. */
val LocalFeedbackTargets = staticCompositionLocalOf<FeedbackTargets?> { null }

/**
 * Names this part of the screen for feedback: in feedback mode, a tap on it picks it. Which part lies inside which is
 * worked out from where they are, so names need no nesting. A part scrolled off the screen is forgotten.
 */
fun Modifier.feedbackTarget(name: String): Modifier = composed {
    val targets = LocalFeedbackTargets.current ?: return@composed Modifier
    val key = remember { Any() }
    val current by rememberUpdatedState(name)
    DisposableEffect(targets) { onDispose { targets.put(key, null) } }
    Modifier.onGloballyPositioned { c ->
        // Cut to the window: a part scrolled half out of view counts only where it can be seen.
        val window = c.findRootCoordinates().size
        val r = c.boundsInWindow()
        val left = r.left.coerceIn(0f, window.width.toFloat())
        val top = r.top.coerceIn(0f, window.height.toFloat())
        val right = r.right.coerceIn(0f, window.width.toFloat())
        val bottom = r.bottom.coerceIn(0f, window.height.toFloat())
        targets.put(key, if (right - left < 1f || bottom - top < 1f) null
            else ComponentPicker.Target(current, Bounds(left.toInt(), top.toInt(), right.toInt(), bottom.toInt())))
    }
}
