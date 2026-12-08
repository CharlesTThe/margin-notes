package app.margin.capture

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import app.margin.MainActivity

/**
 * "Share to Margin": apps like Volkskrant and LinkedIn hand the assistant no link, but they can
 * share one. This screen shows nothing: it hands the link to Margin's assistant, which opens the same chat bar as the
 * side button (with the screenshot, and the article behind it still scrolling). A first version drew its own bar in an
 * ordinary window, which on the A55 blocked scrolling and slid under the keyboard.
 */
class ShareActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)
        val url = LINK.find(text)?.value?.trimEnd('.', ',', ')', '"', '\'')
        val service = MarginAssistantService.instance
        when {
            url == null -> {
                Log.w(CaptureSession.TAG, "share without a link ignored")
                Toast.makeText(this, "Margin: no link in what was shared", Toast.LENGTH_SHORT).show()
            }
            service == null -> {
                // Margin is not the assistant: open Margin, whose home screen shows how to set it.
                Log.w(CaptureSession.TAG, "share while Margin is not the assistant")
                Toast.makeText(this, "Margin: make Margin your digital assistant first", Toast.LENGTH_LONG).show()
                startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            else -> {
                // The title comes from the shared text around the link; the subject only when it is not a generic label.
                val title = text.replace(url, "").trim().trim('-', '–', '|', ':').trim().takeIf { it.isNotEmpty() && it.length <= 200 }
                    ?: subject?.trim()?.takeIf { it.isNotEmpty() && it !in GENERIC_SUBJECTS }
                // The app that shared (Android passes it as the referrer when the share comes through the share menu).
                val from = referrer?.takeIf { it.scheme == "android-app" }?.host?.takeUnless { it == "android" || it == packageName }
                val args = Bundle().apply {
                    putString(CaptureSession.ARG_SHARED_URL, url)
                    putString(CaptureSession.ARG_SHARED_TITLE, title)
                    putString(CaptureSession.ARG_SHARED_FROM, from)
                }
                // No screenshot or screen content now: they would show the share menu (with contacts) and name Margin as
                // the app. The bar fetches both fresh when the first note is sent.
                service.showSession(args, 0)
            }
        }
        finish()
    }

    private companion object {
        val LINK = Regex("https?://\\S+")
        /** Share subjects that are a button label, not the article's title. */
        val GENERIC_SUBJECTS = setOf("Stuur artikel door")
    }
}
