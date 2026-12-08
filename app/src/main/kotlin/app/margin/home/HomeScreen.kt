package app.margin.home

import app.margin.brief
import app.margin.feedback.feedbackTarget
import android.Manifest
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.margin.Margin
import app.margin.core.BinEntry
import app.margin.core.Check
import app.margin.core.FolderState
import app.margin.core.Overview
import app.margin.core.OverviewItem
import app.margin.core.PhoneState
import app.margin.core.SaveResult
import app.margin.core.SetupChecklist
import app.margin.core.EditResult
import app.margin.overview.ArticleCard
import app.margin.setup.Fixes
import app.margin.setup.PhoneChecks
import app.margin.setup.SpeechCheck
import app.margin.waiting.reportWaiting
import java.nio.file.Files
import java.time.OffsetDateTime
import app.margin.core.Row as CheckRow

private data class HomeState(
    val phone: PhoneState? = null,
    val waiting: List<SaveResult.Waiting> = emptyList(),
    val damaged: List<String> = emptyList(),
    val unreadable: List<String> = emptyList(),
    /** Null while loading, or when the notes could not be read (then [problem] says so). */
    val overview: List<OverviewItem>? = null,
    val bin: List<BinEntry> = emptyList(),
    val problem: String? = null,
    /** Things Margin did or could not do on its own, in words: an earlier move, files it could not read. */
    val notices: List<String> = emptyList(),
)

/**
 * The setup checklist, captures still waiting, damaged outbox files, your articles and recently
 * deleted notes. Re-checked at every open, which also finishes interrupted moves and empties old deletes.
 */
@Composable
fun HomeScreen(onOpenArticle: (String) -> Unit) {
    val context = LocalContext.current
    val margin = remember { Margin.get(context) }
    val main = remember { Handler(Looper.getMainLooper()) }
    var state by remember { mutableStateOf(HomeState()) }
    var englishSpeech by remember { mutableStateOf<Boolean?>(null) }
    var showAll by rememberSaveable { mutableStateOf(false) }
    var showBin by rememberSaveable { mutableStateOf(false) }
    var showSwitch by rememberSaveable { mutableStateOf(false) }
    var restored by remember { mutableStateOf<String?>(null) } // how the last Restore went

    fun reload() {
        SpeechCheck.english(context) { englishSpeech = it }
        margin.io.execute {
            // Each part on its own, so one failure never hides the others.
            val problems = mutableListOf<String>()
            fun <T> part(what: String, fallback: T, read: () -> T): T = try {
                read()
            } catch (e: Exception) {
                Log.e("Margin", "home screen: $what failed: ${e.brief()}")
                problems += "$what: ${e.message ?: e.javaClass.simpleName}"
                fallback
            }
            // Opening Margin is also a retry for captures still waiting.
            val waiting = part("retrying waiting notes", null) { margin.saver.flush().filterIsInstance<SaveResult.Waiting>() }
            waiting?.let { reportWaiting(context, it) }
            // A move the phone stopped half-way is finished before the notes are read.
            val notices = mutableListOf<String>()
            part("finishing an interrupted move", Unit) { notices += margin.editor.finishInterrupted().problems }
            part("emptying the bin of old deletes", 0) { margin.bin.purge(OffsetDateTime.now()) }
            // Copies a sync conflict left are merged before the notes are read.
            part("merging sync conflicts", Unit) {
                val merged = margin.merger.mergeAll()
                notices += merged.problems
                if (merged.merged.isNotEmpty()) {
                    notices += "Merged ${merged.merged.size} sync conflict${if (merged.merged.size == 1) "" else "s"} by itself: ${merged.merged.joinToString()}"
                }
                margin.merger.purge()
            }
            part("remembering the phone's build", Unit) { margin.setup.memory = margin.setup.memory.seen(Build.FINGERPRINT) }
            val next = HomeState(
                phone = part("checking the setup", null) { PhoneChecks.read(context, margin, null) },
                waiting = waiting.orEmpty(),
                damaged = part("listing damaged notes", emptyList()) { margin.outbox.damaged() },
                unreadable = margin.outbox.unreadable,
                overview = part("reading your notes", null) {
                    val started = SystemClock.elapsedRealtime()
                    val scan = margin.index.rescan()
                    if (scan.unreadable.isNotEmpty()) notices += "Margin could not read these, so it shows them as they were: ${scan.unreadable.joinToString()}"
                    margin.index.notMarginNotes().takeIf { it.isNotEmpty() }?.let {
                        notices += "Not shown, because they are not Margin notes (or their frontmatter was damaged): ${it.joinToString()}"
                    }
                    Overview.of(margin.index.articles()).also {
                        Log.i("Margin", "overview: ${it.size} articles, ${scan.read} files read, ${SystemClock.elapsedRealtime() - started} ms")
                    }
                },
                bin = part("reading the bin", emptyList()) {
                    margin.bin.unreadable().takeIf { it > 0 }?.let { notices += "$it deleted notes in Margin's bin cannot be read." }
                    margin.bin.entries()
                },
                problem = problems.takeIf { it.isNotEmpty() }?.joinToString("\n", prefix = "Margin could not read everything:\n"),
                notices = notices,
            )
            main.post { state = next }
        }
    }

    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { reload() }

    fun fix(row: CheckRow) {
        val permission = when (row.check) {
            Check.NOTIFICATIONS -> Manifest.permission.POST_NOTIFICATIONS
            Check.MICROPHONE -> Manifest.permission.RECORD_AUDIO
            else -> null
        }
        when {
            // First tap: Android's own prompt. After that Android may not show it again, so the settings page (decision 12).
            permission != null && !margin.setup.asked(permission) -> {
                margin.setup.markAsked(permission)
                askPermission.launch(permission)
            }
            row.check == Check.NOTES_FOLDER && state.phone?.notesFolder == FolderState.MISSING -> margin.io.execute {
                try {
                    Files.createDirectories(margin.root)
                } catch (e: Exception) {
                    Log.w("Margin", "setup: could not create the notes folder: ${e.brief()}")
                }
                main.post { reload() }
            }
            row.check == Check.SPEECH_MODEL -> SpeechCheck.download(context) { reload() }
            else -> Fixes.open(context, row.check, state.phone?.syncApp)
        }
    }

    fun tick(check: Check, done: Boolean) {
        margin.io.execute {
            margin.setup.memory = if (done) margin.setup.memory.confirm(check) else margin.setup.memory.unconfirm(check)
            main.post { reload() }
        }
    }

    LifecycleResumeEffect(Unit) {
        reload() // every open, and every return from a settings screen
        onPauseOrDispose { }
    }

    Scaffold { inner ->
        LazyColumn(
            Modifier.fillMaxSize().padding(inner).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Text("Margin", style = MaterialTheme.typography.headlineMedium) }
            state.problem?.let { p -> item { Text(p) } }
            state.phone?.let { phone ->
                setupSection(SetupChecklist.rows(phone.copy(englishSpeech = englishSpeech)), showAll, { showAll = it }, ::fix, ::tick)
            }
            if (state.waiting.isNotEmpty()) item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${state.waiting.size} saved on the phone, not yet in your folder:")
                    state.waiting.map { it.reason }.distinct().forEach { Text("· $it", style = MaterialTheme.typography.bodySmall) }
                    Button(onClick = { reload() }) { Text("Try again") }
                }
            }
            if (state.damaged.isNotEmpty()) item {
                Text("Unreadable captures kept aside in Margin's storage: ${state.damaged.joinToString()}")
            }
            if (state.unreadable.isNotEmpty()) item {
                Text("Captures Margin cannot read right now (tried again each time): ${state.unreadable.joinToString()}")
            }
            item { HorizontalDivider() }
            state.notices.forEach { n -> item { Text(n, style = MaterialTheme.typography.bodySmall) } }
            item { Text("Your articles", Modifier.feedbackTarget("Your articles heading"), style = MaterialTheme.typography.titleMedium) }
            if (state.overview?.isEmpty() == true) item { Text("No notes yet. Hold the side button over an article to make one.") }
            items(state.overview.orEmpty(), key = { it.article.notePath }) { o ->
                ArticleCard(o, margin.root) { onOpenArticle(o.article.notePath) }
            }
            restored?.let { r -> item { Text(r) } }
            binSection(state.bin, showBin, { showBin = it }) { entry ->
                margin.io.execute {
                    val said = try {
                        when (val r = margin.editor.restore(entry.id)) {
                            is EditResult.Done -> "Put back in ${entry.articleTitle}."
                            is EditResult.Gone -> "Not put back: ${r.message} It stays under Recently deleted."
                        }
                    } catch (e: Exception) {
                        Log.e("Margin", "home screen: restore failed: ${e.brief()}")
                        "Not put back: ${e.message ?: e.javaClass.simpleName}. It stays under Recently deleted."
                    }
                    main.post { restored = said; reload() }
                }
            }
            switchPhoneSection(state.waiting.size, showSwitch) { showSwitch = it }
        }
    }
}
