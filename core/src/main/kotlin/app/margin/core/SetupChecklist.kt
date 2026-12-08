package app.margin.core

/** Every setting Margin depends on (PRD, Setup checklist), in the order the checklist shows them. */
enum class Check {
    ASSISTANT, SCREEN_CONTENT, SIDE_BUTTON, FILE_ACCESS, NOTES_FOLDER, NOTIFICATIONS, MARGIN_BATTERY,
    SAMSUNG_SLEEP, SYNC_INSTALLED, SYNC_BATTERY, SYNC_SHARED, MICROPHONE, SPEECH_MODEL,
}

/**
 * OK: fine. FIX: Margin sees it is wrong. CONFIRM: Margin cannot see it, so you tick it once it is done.
 * LATER: only needed for a part of Margin that is not built or set up yet.
 */
enum class Status { OK, FIX, CONFIRM, LATER }

/** Documents/Margin: there and writable, missing (Margin can create it), or there but not writable. */
enum class FolderState { OK, MISSING, BLOCKED }

/** One line of the checklist. [fix] is the label of the button that opens the right screen. */
data class Row(val check: Check, val status: Status, val title: String, val detail: String, val fix: String)

/** What Margin read from the phone just now, plus what it remembers ([memory]). */
data class PhoneState(
    val isAssistant: Boolean,
    /** Android's "use text from screen" and "use screenshot" settings for the assistant; null when Margin cannot read them. */
    val screenContent: Boolean?,
    val screenshots: Boolean?,
    /** The last summon in an ordinary app brought neither screen text nor a screenshot. */
    val lastSummonEmpty: Boolean,
    val fileAccess: Boolean,
    val notesFolder: FolderState,
    val notifications: Boolean,
    val marginUnrestricted: Boolean,
    /** The sync app's package name (Syncthing-Fork) when it is installed. */
    val syncApp: String?,
    val syncAppUnrestricted: Boolean,
    val microphone: Boolean,
    /** An English on-device speech model is installed; null until the phone has answered. */
    val englishSpeech: Boolean?,
    /** False until dictation is built: until then its rows wait instead of warning. */
    val dictationBuilt: Boolean,
    val memory: SetupMemory,
)

object SetupChecklist {
    /** The switch's name on the A55 (One UI 9.0, Dutch), read from the phone on 14 Nov 2026. */
    const val SCREEN_SWITCH = "Scherm- en app-gegevens gebruiken"

    /** The detail of a row you ticked yourself; the home screen offers Undo on it. */
    const val TICKED = "You ticked this as done."

    fun rows(s: PhoneState): List<Row> = listOf(
        plain(Check.ASSISTANT, s.isAssistant, "Margin is your digital assistant",
            "Holding the side button opens Margin.",
            "Margin is not the digital assistant, so holding the side button does not open it.", "Choose Margin"),
        screenContent(s),
        tick(s, Check.SIDE_BUTTON, "Side button opens the assistant",
            "Margin cannot see this. On the screen that opens, set press and hold to the digital assistant.", "Open side button"),
        plain(Check.FILE_ACCESS, s.fileAccess, "All files access",
            "Margin can change notes that Syncthing brings in from your laptop.",
            "Without it Margin cannot change notes that Syncthing brings in from your laptop.", "Allow"),
        folder(s),
        plain(Check.NOTIFICATIONS, s.notifications, "Notifications",
            "Margin tells you when a note is saved on the phone but not yet in your folder.",
            "Margin cannot tell you when a note is saved on the phone but not yet in your folder.", "Allow"),
        plain(Check.MARGIN_BATTERY, s.marginUnrestricted, "Margin's battery: unrestricted",
            "Android lets Margin keep trying to save waiting notes.",
            "Android may stop Margin from saving waiting notes in the background.", "Allow"),
        samsungSleep(s),
        // Syncthing-Fork carries the notes to the laptop and back.
        if (s.syncApp == null) later(Check.SYNC_INSTALLED, "Syncthing-Fork installed", "Needed once you sync your notes with the laptop.", "Get Syncthing-Fork")
        else Row(Check.SYNC_INSTALLED, Status.OK, "Syncthing-Fork installed", "Installed.", "Get Syncthing-Fork"),
        if (s.syncApp == null) later(Check.SYNC_BATTERY, "Syncthing-Fork's battery: unrestricted", "Once Syncthing-Fork is installed.", "Open Syncthing-Fork's info")
        else plain(Check.SYNC_BATTERY, s.syncAppUnrestricted, "Syncthing-Fork's battery: unrestricted",
            "Android lets Syncthing-Fork sync in the background.",
            "Android may stop Syncthing-Fork from syncing. In its app info, Batterij → Onbeperkt.", "Open Syncthing-Fork's info"),
        if (s.syncApp == null) later(Check.SYNC_SHARED, "Notes folder shared with the laptop", "Once Syncthing-Fork is installed.", "Open Syncthing-Fork")
        else tick(s, Check.SYNC_SHARED, "Notes folder shared with the laptop",
            "Margin cannot see Syncthing-Fork's settings. Share Documents/Margin with your laptop as Send & Receive, and add .*.tmp to its ignore patterns.", "Open Syncthing-Fork"),
        dictation(s, Check.MICROPHONE, s.microphone, "Microphone", "Allow"),
        dictation(s, Check.SPEECH_MODEL, s.englishSpeech == true, "English speech, offline (the A55 offers no Dutch)", "Download"),
    )

    /** The rows that need you now: Margin saw a problem, or asks you to check something it cannot see. */
    fun needsYou(rows: List<Row>): Int = rows.count { it.status == Status.FIX || it.status == Status.CONFIRM }

    private fun plain(check: Check, ok: Boolean, title: String, okDetail: String, fixDetail: String, fix: String) =
        if (ok) Row(check, Status.OK, title, okDetail, fix) else Row(check, Status.FIX, title, fixDetail, fix)

    private fun later(check: Check, title: String, detail: String, fix: String) = Row(check, Status.LATER, title, detail, fix)

    private fun tick(s: PhoneState, check: Check, title: String, ask: String, fix: String): Row = when {
        check in s.memory.confirmed -> Row(check, Status.OK, title, TICKED, fix)
        s.memory.updated && check in SetupMemory.RECHECK_AFTER_UPDATE ->
            Row(check, Status.CONFIRM, title, "Your phone had a system update, which can undo this. $ask", fix)
        else -> Row(check, Status.CONFIRM, title, ask, fix)
    }

    /**
     * Samsung's never-sleeping list. Tested on the A55 on 15 Nov 2026: Samsung does not offer an app whose battery is
     * Onbeperkt for that list, and waiting notes still reached the folder in the background. So Onbeperkt battery
     * (Margin's, and Syncthing-Fork's once installed) covers this row; only without it does Margin ask you to tick it.
     */
    private fun samsungSleep(s: PhoneState): Row {
        val title = "Never sleeping apps (Samsung)"
        val fix = "Open battery"
        if (s.marginUnrestricted && (s.syncApp == null || s.syncAppUnrestricted)) {
            return Row(Check.SAMSUNG_SLEEP, Status.OK, title, "Covered: with an Onbeperkt battery Samsung does not offer these apps for the list, and notes still reach the folder in the background.", fix)
        }
        return tick(s, Check.SAMSUNG_SLEEP, title,
            "Margin cannot see Samsung's list. In Limieten achtergrondgebruik → Nooit autom. sluimerende apps, add Margin" +
                (if (s.syncApp != null) " and Syncthing-Fork." else "."), fix)
    }

    private fun screenContent(s: PhoneState): Row {
        val title = "Margin sees the screen"
        val fix = "Open assistant settings"
        val off = listOfNotNull("screen text".takeIf { s.screenContent == false }, "screenshots".takeIf { s.screenshots == false })
        return when {
            off.isNotEmpty() -> Row(Check.SCREEN_CONTENT, Status.FIX, title,
                "The assistant gets no ${off.joinToString(" and no ")}. Switch on “$SCREEN_SWITCH”; changing assistant can switch it off.", fix)
            s.lastSummonEmpty -> Row(Check.SCREEN_CONTENT, Status.FIX, title,
                "Your last summon brought no screenshot and no screen text. Check “$SCREEN_SWITCH”.", fix)
            else -> Row(Check.SCREEN_CONTENT, Status.OK, title, "Notes get a screenshot and the text on the screen.", fix)
        }
    }

    private fun folder(s: PhoneState): Row {
        val title = "Documents/Margin"
        return when (s.notesFolder) {
            FolderState.OK -> Row(Check.NOTES_FOLDER, Status.OK, title, "Your notes folder is there and Margin can write in it.", "Open file access")
            FolderState.MISSING -> Row(Check.NOTES_FOLDER, Status.FIX, title, "Your notes folder is missing. Margin can create it.", "Create the folder")
            FolderState.BLOCKED -> Row(Check.NOTES_FOLDER, Status.FIX, title, "Margin cannot write in your notes folder.", "Open file access")
        }
    }

    private fun dictation(s: PhoneState, check: Check, ok: Boolean, title: String, fix: String) = when {
        ok -> Row(check, Status.OK, title, "Ready for dictation.", fix)
        !s.dictationBuilt -> later(check, title, "Needed for dictation, which comes later.", fix)
        else -> Row(check, Status.FIX, title, "Dictation needs this.", fix)
    }
}
