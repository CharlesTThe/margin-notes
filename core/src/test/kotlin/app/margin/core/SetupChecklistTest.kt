package app.margin.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SetupChecklistTest {
    private val ticked = SetupMemory("b1", setOf(Check.SIDE_BUTTON, Check.SAMSUNG_SLEEP, Check.SYNC_SHARED))
    private val allGood = PhoneState(
        isAssistant = true, screenContent = true, screenshots = true, lastSummonEmpty = false,
        fileAccess = true, notesFolder = FolderState.OK, notifications = true, marginUnrestricted = true,
        syncApp = "com.github.catfriend1.syncthingfork", syncAppUnrestricted = true,
        microphone = true, englishSpeech = true, dictationBuilt = true, memory = ticked,
    )

    private fun row(s: PhoneState, c: Check) = SetupChecklist.rows(s).single { it.check == c }

    @Test
    fun aPhoneThatIsFullySetUpNeedsNothing() {
        val rows = SetupChecklist.rows(allGood)
        assertEquals(Check.entries, rows.map { it.check })
        assertTrue(rows.all { it.status == Status.OK })
        assertEquals(0, SetupChecklist.needsYou(rows))
    }

    @Test
    fun notTheAssistantNeedsFixing() {
        assertEquals(Status.FIX, row(allGood.copy(isAssistant = false), Check.ASSISTANT).status)
    }

    @Test
    fun aScreenSwitchThatIsOffNeedsFixingAndNamesTheSwitch() {
        val r = row(allGood.copy(screenContent = false), Check.SCREEN_CONTENT)
        assertEquals(Status.FIX, r.status)
        assertTrue(SetupChecklist.SCREEN_SWITCH in r.detail, r.detail)
        assertEquals(Status.FIX, row(allGood.copy(screenshots = false), Check.SCREEN_CONTENT).status)
    }

    @Test
    fun anEmptySummonNeedsFixingEvenWhenTheSwitchesCannotBeRead() {
        val s = allGood.copy(screenContent = null, screenshots = null, lastSummonEmpty = true)
        assertEquals(Status.FIX, row(s, Check.SCREEN_CONTENT).status)
        assertEquals(Status.OK, row(s.copy(lastSummonEmpty = false), Check.SCREEN_CONTENT).status)
    }

    @Test
    fun whatMarginCannotSeeAsksToBeTicked() {
        val s = allGood.copy(marginUnrestricted = false, memory = SetupMemory("b1"))
        listOf(Check.SIDE_BUTTON, Check.SAMSUNG_SLEEP, Check.SYNC_SHARED).forEach {
            assertEquals(Status.CONFIRM, row(s, it).status, it.name)
        }
    }

    @Test
    fun afterASystemUpdateTheSamsungRowsSaySo() {
        val s = allGood.copy(marginUnrestricted = false, memory = ticked.seen("b2"))
        assertTrue(row(s, Check.SAMSUNG_SLEEP).detail.startsWith("Your phone had a system update"))
        assertTrue(row(s, Check.SIDE_BUTTON).detail.startsWith("Your phone had a system update"))
        assertEquals(Status.OK, row(s, Check.SYNC_SHARED).status)
    }

    @Test
    fun anOnbeperktBatteryCoversSamsungsSleepingList() {
        // Tested on the A55 on 15 Nov 2026: Samsung offers no app with Onbeperkt battery for its never-sleeping list,
        // and waiting notes reached the folder in the background without it.
        val untouched = allGood.copy(memory = SetupMemory("b1"))
        assertEquals(Status.OK, row(untouched, Check.SAMSUNG_SLEEP).status)
        assertEquals(Status.OK, row(untouched.copy(syncApp = null, syncAppUnrestricted = false), Check.SAMSUNG_SLEEP).status)
        assertEquals(Status.CONFIRM, row(untouched.copy(syncAppUnrestricted = false), Check.SAMSUNG_SLEEP).status)
        assertEquals(Status.OK, row(allGood.copy(memory = SetupMemory("b1").seen("b2")), Check.SAMSUNG_SLEEP).status)
    }

    @Test
    fun withoutSyncthingItsRowsWait() {
        val s = allGood.copy(syncApp = null, syncAppUnrestricted = false, memory = SetupMemory("b1"))
        listOf(Check.SYNC_INSTALLED, Check.SYNC_BATTERY, Check.SYNC_SHARED).forEach {
            assertEquals(Status.LATER, row(s, it).status, it.name)
        }
        assertTrue("Syncthing-Fork" !in row(s.copy(marginUnrestricted = false), Check.SAMSUNG_SLEEP).detail)
        assertTrue("Syncthing-Fork" in row(allGood.copy(marginUnrestricted = false, memory = SetupMemory("b1")), Check.SAMSUNG_SLEEP).detail)
    }

    @Test
    fun dictationRowsWaitUntilDictationIsBuilt() {
        val s = allGood.copy(microphone = false, englishSpeech = false, dictationBuilt = false)
        assertEquals(Status.LATER, row(s, Check.MICROPHONE).status)
        assertEquals(Status.LATER, row(s, Check.SPEECH_MODEL).status)
        assertEquals(Status.FIX, row(s.copy(dictationBuilt = true), Check.MICROPHONE).status)
        assertEquals(Status.FIX, row(s.copy(dictationBuilt = true), Check.SPEECH_MODEL).status)
        assertEquals(Status.OK, row(s.copy(microphone = true), Check.MICROPHONE).status)
    }

    @Test
    fun aMissingFolderCanBeCreatedAndABlockedOneOpensFileAccess() {
        assertEquals("Create the folder", row(allGood.copy(notesFolder = FolderState.MISSING), Check.NOTES_FOLDER).fix)
        assertEquals("Open file access", row(allGood.copy(notesFolder = FolderState.BLOCKED), Check.NOTES_FOLDER).fix)
        assertEquals(Status.FIX, row(allGood.copy(notesFolder = FolderState.BLOCKED), Check.NOTES_FOLDER).status)
    }

    @Test
    fun needsYouCountsFixesAndTicksButNotWhatWaits() {
        val s = allGood.copy(isAssistant = false, marginUnrestricted = false, memory = SetupMemory("b1"), microphone = false, dictationBuilt = false)
        // assistant and Margin's battery (!), side button, Samsung, folder shared (?); the microphone waits
        assertEquals(5, SetupChecklist.needsYou(SetupChecklist.rows(s)))
    }
}
