package app.margin.capture

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.WindowInsets
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout

/**
 * The capture bar: a rounded note field and a round send button, like a chat app's message bar (the first
 * version, a sheet, covered too much of the article). It sits at the bottom, just above the keyboard. Everything outside
 * [bar] is transparent and passes touches to the app behind (see CaptureSession.onComputeInsets).
 * Tap send to save the note; hold it to make the next note start a new article instead of joining the current one.
 * Closing the keyboard (the phone's back button, or the keyboard's own hide key) saves and closes in one go.
 */
class CaptureBar(context: Context, onSend: () -> Unit, onNewArticle: () -> Unit, onKeyboardClosed: () -> Unit) {
    private val density = context.resources.displayMetrics.density
    private fun dp(v: Int) = (v * density).toInt()

    val note = EditText(context).apply {
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        maxLines = 5
        minHeight = dp(48)
        setPadding(dp(16), dp(10), dp(16), dp(10))
        setTextColor(Color.BLACK)
        setHintTextColor(Color.GRAY)
        background = GradientDrawable().apply {
            setColor(Color.WHITE)
            cornerRadius = dp(24).toFloat()
        }
        elevation = dp(2).toFloat()
    }

    private val send = ImageButton(context).apply {
        setImageResource(android.R.drawable.ic_menu_send)
        imageTintList = ColorStateList.valueOf(Color.WHITE)
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.rgb(0, 128, 105))
        }
        elevation = dp(2).toFloat()
        contentDescription = "Save note"
        setOnClickListener { onSend() }
        setOnLongClickListener { onNewArticle(); true }
    }

    /** The only part that takes touches. */
    val bar = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.BOTTOM
        setPadding(dp(8), dp(6), dp(8), dp(6))
        addView(note, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        addView(send, LinearLayout.LayoutParams(dp(48), dp(48)).apply { leftMargin = dp(6) })
    }

    val root = FrameLayout(context).apply {
        addView(bar, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        // Android 15+ no longer shrinks the window for the keyboard (apps are drawn edge to edge): lift the bar by the
        // keyboard's height so it sits right above it (otherwise the bar is hidden under the keyboard).
        setOnApplyWindowInsetsListener { v, insets ->
            v.setPadding(0, 0, 0, insets.getInsets(WindowInsets.Type.ime() or WindowInsets.Type.navigationBars()).bottom)
            val visible = insets.isVisible(WindowInsets.Type.ime())
            // Back closes the keyboard before anything else sees it, so a keyboard closing is taken as "done".
            if (keyboardShown && !visible && !hidingKeyboardOurselves) main.post(onKeyboardClosed)
            if (visible) hidingKeyboardOurselves = false
            keyboardShown = visible
            insets
        }
    }

    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private var keyboardShown = false
    private var hidingKeyboardOurselves = false

    /** Hides the keyboard without closing (for a fresh screenshot). */
    fun hideKeyboardQuietly() {
        hidingKeyboardOurselves = true
        context().getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(note.windowToken, 0)
    }

    private fun context() = note.context

    /** Where the note will go, shown in the empty field: "Note · de Volkskrant", "Add to 11:40 · de Volkskrant". */
    fun showHint(text: String) {
        note.hint = text
    }
}
