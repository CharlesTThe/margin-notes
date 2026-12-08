package app.margin.setup

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import app.margin.waiting.Notices

/** When the phone has started: if it runs a new build, a system update happened. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val prefs = SetupPrefs(context)
        val before = prefs.memory
        prefs.memory = before.seen(Build.FINGERPRINT)
        if (before.wasUpdated(Build.FINGERPRINT)) {
            Log.i("Margin", "setup: system updated to ${Build.FINGERPRINT}")
            Notices.systemUpdated(context)
        }
    }
}
