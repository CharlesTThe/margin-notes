package app.margin.core

/**
 * What Margin remembers between opens: the phone's build when it last looked ([build], Android's build fingerprint),
 * the settings you ticked as done because Margin cannot see them ([confirmed]), and whether a system update since then
 * still needs you to check Samsung's settings again ([updated]).
 */
data class SetupMemory(
    val build: String? = null,
    val confirmed: Set<Check> = emptySet(),
    val updated: Boolean = false,
) {
    /** True when the phone ran another build before: a system update happened since Margin last looked. */
    fun wasUpdated(currentBuild: String): Boolean = build != null && build != currentBuild

    /** Margin opened, or the phone started, on [currentBuild]. A new build undoes the ticks Samsung's updates can undo. */
    fun seen(currentBuild: String): SetupMemory = when {
        build == null -> copy(build = currentBuild)
        build == currentBuild -> this
        else -> copy(build = currentBuild, confirmed = confirmed - RECHECK_AFTER_UPDATE, updated = true)
    }

    /** You ticked [check] as done. The update reminder ends once every setting it names is ticked again. */
    fun confirm(check: Check): SetupMemory {
        val now = confirmed + check
        return copy(confirmed = now, updated = updated && !now.containsAll(RECHECK_AFTER_UPDATE))
    }

    fun unconfirm(check: Check): SetupMemory = copy(confirmed = confirmed - check)

    companion object {
        /** Samsung settings a system update is known to reset (PRD, Phone-agnostic: "a firmware update can undo this"). */
        val RECHECK_AFTER_UPDATE = setOf(Check.SAMSUNG_SLEEP, Check.SIDE_BUTTON)
    }
}
