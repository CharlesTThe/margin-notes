package app.margin.setup

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import app.margin.core.Check

/**
 * Opens the screen that fixes a row. Each row has a list of screens, tried in order; the intents were checked on the
 * A55 on 14 Nov 2026. If none opens, a short message says where to look.
 */
object Fixes {
    /** Samsung's "press and hold the side button" page. */
    private const val SAMSUNG_SIDE_KEY = "com.samsung.android.intent.action.SIDE_KEY_LONG_PRESS_SETTINGS"
    /** Samsung's Battery screen; the never-sleeping list itself refuses other apps. */
    private const val SAMSUNG_BATTERY = "com.samsung.android.sm.ACTION_BATTERY"
    /** Syncthing-Fork's page on F-Droid, where it is published. */
    private const val SYNC_APP_PAGE = "https://f-droid.org/packages/com.github.catfriend1.syncthingfork/"

    private val WHERE = mapOf(
        Check.ASSISTANT to "Settings → Apps → Choose default apps → Digital assistant app",
        Check.SCREEN_CONTENT to "Settings → Apps → Choose default apps → Digital assistant app",
        Check.SIDE_BUTTON to "Settings → Advanced features → Side button",
        Check.SAMSUNG_SLEEP to "Settings → Battery → Limieten achtergrondgebruik",
    )

    @SuppressLint("BatteryLife") // Margin is sideloaded for one person; the Play Store rule about this dialog does not apply
    fun open(context: Context, check: Check, syncApp: String?) {
        val p = context.packageName
        fun appInfo(pkg: String) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
        val tries: List<Intent> = when (check) {
            Check.ASSISTANT, Check.SCREEN_CONTENT ->
                listOf(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS), Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
            Check.SIDE_BUTTON -> listOf(Intent(SAMSUNG_SIDE_KEY))
            Check.FILE_ACCESS, Check.NOTES_FOLDER ->
                listOf(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$p")))
            Check.NOTIFICATIONS -> listOf(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, p))
            Check.MARGIN_BATTERY -> listOf(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$p")), appInfo(p))
            Check.SAMSUNG_SLEEP -> listOf(Intent(SAMSUNG_BATTERY), Intent(Intent.ACTION_POWER_USAGE_SUMMARY))
            Check.SYNC_INSTALLED -> listOf(Intent(Intent.ACTION_VIEW, Uri.parse(SYNC_APP_PAGE)))
            Check.SYNC_BATTERY -> listOfNotNull(syncApp?.let(::appInfo))
            Check.SYNC_SHARED -> listOfNotNull(syncApp?.let { context.packageManager.getLaunchIntentForPackage(it) })
            Check.MICROPHONE -> listOf(appInfo(p))
            Check.SPEECH_MODEL -> emptyList() // handled by SpeechCheck.download
        }
        for (intent in tries) {
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                Log.i("Margin", "setup: opened ${intent.action} for $check")
                return
            } catch (e: ActivityNotFoundException) {
                Log.i("Margin", "setup: no screen for ${intent.action}")
            } catch (e: SecurityException) {
                Log.i("Margin", "setup: not allowed to open ${intent.action}")
            }
        }
        Log.w("Margin", "setup: none of the ${tries.size} screens for $check could be opened")
        Toast.makeText(context, WHERE[check]?.let { "Open $it" } ?: "Margin could not open this screen", Toast.LENGTH_LONG).show()
    }
}
