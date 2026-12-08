package app.margin.setup

import app.margin.brief
import android.content.Context
import android.content.Intent
import android.speech.ModelDownloadListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log

/**
 * Whether the phone's on-device recogniser has English installed, and starting its download. Uses the same calls
 * as tested on a Galaxy A55 (13 Nov 2026). Call on the main thread; Android requires it for SpeechRecognizer.
 */
object SpeechCheck {
    private const val LANGUAGE = "en-GB" // the model downloaded and dictated with on the test phone

    private fun intent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE, LANGUAGE)

    /** [done] gets true or false, or null when the phone could not say. */
    fun english(context: Context, done: (Boolean?) -> Unit) {
        if (!SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) return done(false)
        val r = try {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        } catch (e: Exception) {
            Log.w("Margin", "setup: speech check could not start: ${e.brief()}")
            return done(null)
        }
        r.checkRecognitionSupport(intent(), context.mainExecutor, object : RecognitionSupportCallback {
            override fun onSupportResult(support: RecognitionSupport) {
                r.destroy()
                Log.i("Margin", "setup: speech installed ${support.installedOnDeviceLanguages}")
                done(support.installedOnDeviceLanguages.any { it.startsWith("en") })
            }

            override fun onError(error: Int) {
                Log.w("Margin", "setup: speech check error $error")
                r.destroy()
                done(null)
            }
        })
    }

    fun download(context: Context, done: () -> Unit) {
        val r = try {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        } catch (e: Exception) {
            Log.w("Margin", "setup: speech download could not start: ${e.brief()}")
            return done()
        }
        r.triggerModelDownload(intent(), context.mainExecutor, object : ModelDownloadListener {
            override fun onProgress(completedPercent: Int) {}
            override fun onSuccess() { r.destroy(); done() }
            override fun onScheduled() { r.destroy(); done() }
            override fun onError(error: Int) { Log.w("Margin", "setup: speech download error $error"); r.destroy(); done() }
        })
    }
}
