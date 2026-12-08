package app.margin.setup

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Environment
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import app.margin.Margin
import app.margin.core.FolderState
import app.margin.core.PhoneState
import java.nio.file.Files

/** Reads every setting the checklist shows. Call on Margin's background thread: it looks at the notes folder. */
object PhoneChecks {
    val SYNC_APPS = listOf("com.github.catfriend1.syncthingfork")

    /** Becomes true once dictation is built; until then the microphone and speech rows wait. */
    const val DICTATION_BUILT = false

    fun read(context: Context, margin: Margin, englishSpeech: Boolean?): PhoneState {
        val power = context.getSystemService(PowerManager::class.java)
        val syncApp = SYNC_APPS.firstOrNull { installed(context, it) }
        val state = PhoneState(
            isAssistant = context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_ASSISTANT),
            screenContent = secure(context, "assist_structure_enabled"),
            screenshots = secure(context, "assist_screenshot_enabled"),
            lastSummonEmpty = margin.setup.lastSummonEmpty,
            fileAccess = Environment.isExternalStorageManager(),
            notesFolder = when {
                Files.isDirectory(margin.root) -> if (Files.isWritable(margin.root)) FolderState.OK else FolderState.BLOCKED
                Files.exists(margin.root) -> FolderState.BLOCKED // something that is not a folder is in the way
                else -> FolderState.MISSING
            },
            notifications = NotificationManagerCompat.from(context).areNotificationsEnabled(),
            marginUnrestricted = power.isIgnoringBatteryOptimizations(context.packageName),
            syncApp = syncApp,
            syncAppUnrestricted = syncApp != null && power.isIgnoringBatteryOptimizations(syncApp),
            microphone = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
            englishSpeech = englishSpeech,
            dictationBuilt = DICTATION_BUILT,
            memory = margin.setup.memory,
        )
        // Read on a test phone, to settle whether Margin may read the two switches.
        Log.i("Margin", "setup: assist_structure_enabled=${state.screenContent} assist_screenshot_enabled=${state.screenshots}")
        return state
    }

    /** True when the assistant's screen switches are known to be off; used by the bar at a summon. */
    fun screenContentOff(context: Context): Boolean =
        secure(context, "assist_structure_enabled") == false || secure(context, "assist_screenshot_enabled") == false

    /**
     * Android's assistant switches. Not public, but marked readable for apps in Android's source; null when this phone
     * refuses or does not have them, and the empty-summon check takes over.
     */
    private fun secure(context: Context, name: String): Boolean? = try {
        Settings.Secure.getInt(context.contentResolver, name) != 0
    } catch (e: Settings.SettingNotFoundException) {
        null
    } catch (e: SecurityException) {
        null
    }

    private fun installed(context: Context, pkg: String): Boolean = try {
        context.packageManager.getPackageInfo(pkg, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }
}
