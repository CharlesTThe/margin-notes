package app.margin.setup

import android.content.Context
import app.margin.core.Check
import app.margin.core.SetupMemory

/** What Margin remembers between opens, in Android's small settings store (private to Margin). */
class SetupPrefs(context: Context) {
    private val p = context.getSharedPreferences("setup", Context.MODE_PRIVATE)

    var memory: SetupMemory
        get() = SetupMemory(
            build = p.getString("build", null),
            confirmed = p.getStringSet("confirmed", emptySet()).orEmpty().mapNotNull { runCatching { Check.valueOf(it) }.getOrNull() }.toSet(),
            updated = p.getBoolean("updated", false),
        )
        set(m) {
            // commit, not apply: the start-up receiver may be stopped right after writing.
            p.edit().putString("build", m.build).putStringSet("confirmed", m.confirmed.map { it.name }.toSet())
                .putBoolean("updated", m.updated).commit()
        }

    var lastSummonEmpty: Boolean
        get() = p.getBoolean("lastSummonEmpty", false)
        set(v) { p.edit().putBoolean("lastSummonEmpty", v).apply() }

    /** Whether Margin has shown Android's prompt for a permission before. */
    fun asked(permission: String): Boolean = p.getBoolean("asked:$permission", false)
    fun markAsked(permission: String) { p.edit().putBoolean("asked:$permission", true).apply() }
}
