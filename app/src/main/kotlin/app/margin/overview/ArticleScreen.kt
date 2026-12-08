package app.margin.overview

import app.margin.brief
import app.margin.feedback.feedbackTarget
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.margin.Margin
import app.margin.core.ArticleView
import app.margin.core.CaptureView
import app.margin.core.ConflictMerger
import app.margin.core.EditResult
import app.margin.core.Overview
import app.margin.core.OverviewItem
import kotlinx.coroutines.launch
import java.nio.file.Path
import java.time.format.DateTimeFormatter

private val DAY = DateTimeFormatter.ofPattern("d MMM yyyy")
private val TIME = DateTimeFormatter.ofPattern("HH:mm")
private val DAY_TIME = DateTimeFormatter.ofPattern("d MMM HH:mm")

/**
 * One article with all its notes, oldest first, each with where you were in the article, and Edit, Move and Delete under each note.
 */
@Composable
fun ArticleScreen(notePath: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val margin = remember { Margin.get(context) }
    val main = remember { Handler(Looper.getMainLooper()) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var item by remember { mutableStateOf<OverviewItem?>(null) }
    var others by remember { mutableStateOf<List<OverviewItem>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) } // the database could not be read or brought up to date
    var open by remember { mutableStateOf<List<ConflictMerger.Open>>(emptyList()) } // sync conflicts Margin cannot settle alone
    var full by remember { mutableStateOf<Path?>(null) }
    // By capture id, so an open dialog and the text typed in it survive turning the phone.
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var draft by rememberSaveable { mutableStateOf<String?>(null) } // your text, kept when a save did not happen
    var movingId by rememberSaveable { mutableStateOf<String?>(null) }
    var version by remember { mutableIntStateOf(0) }
    BackHandler(onBack = onBack)

    // A return to Margin reloads this screen, so a change made on the laptop in between shows.
    var opened by remember { mutableStateOf(false) }
    LifecycleResumeEffect(notePath) {
        if (opened) version++ else opened = true
        onPauseOrDispose { }
    }

    /** Brings the database up to date; a sentence for the screen when that failed. */
    fun refresh(): String? = try {
        margin.index.rescan()
        null
    } catch (e: Exception) {
        Log.w("Margin", "database not updated: ${e.brief()}")
        "Margin could not bring its list up to date, so this may not show the latest changes: ${e.message ?: e.javaClass.simpleName}"
    }

    LaunchedEffect(notePath, version) {
        margin.io.execute {
            // Copies a sync conflict left beside this note are merged first; what needs a choice stays.
            val merge = try {
                margin.merger.mergeAll(notePath)
            } catch (e: Exception) {
                Log.w("Margin", "article screen: sync conflicts not merged: ${e.brief()}")
                null
            }
            val stale = (listOfNotNull(refresh()) + merge?.problems.orEmpty()).joinToString("\n").ifEmpty { null }
            val all = try {
                Overview.of(margin.index.articles())
            } catch (e: Exception) {
                Log.e("Margin", "article screen: database not read: ${e.brief()}")
                null
            }
            main.post {
                if (all != null) {
                    item = all.firstOrNull { it.article.notePath == notePath }
                    others = all.filter { it.article.notePath != notePath }
                }
                open = merge?.open.orEmpty()
                problem = if (all == null) "Margin could not read its list of notes. Go back and open the article again." else stale
                loaded = true
            }
        }
    }

    /**
     * Runs [change] on Margin's file thread, brings the database up to date, and shows how it went. [onGone] runs when
     * nothing was changed.
     */
    fun act(
        change: () -> EditResult,
        done: (EditResult.Done) -> String?,
        undo: ((EditResult.Done) -> Unit)? = null,
        onGone: () -> Unit = {},
    ) {
        margin.io.execute {
            val result = try {
                change()
            } catch (e: Exception) {
                Log.e("Margin", "article screen: change failed: ${e.brief()}")
                EditResult.Gone("Margin could not change the note: ${e.message ?: e.javaClass.simpleName}")
            }
            refresh()
            main.post {
                version++
                val message = when (result) {
                    is EditResult.Done -> listOfNotNull(done(result), result.warning).joinToString("\n").ifEmpty { null }
                    is EditResult.Gone -> { onGone(); result.message }
                } ?: return@post
                scope.launch {
                    val answer = snackbar.showSnackbar(message, actionLabel = undo?.let { "Undo" }, duration = SnackbarDuration.Long)
                    if (answer == SnackbarResult.ActionPerformed && result is EditResult.Done) undo?.invoke(result)
                }
            }
        }
    }

    fun undoDelete(done: EditResult.Done) {
        val entry = done.binEntry ?: return
        act({ margin.editor.restore(entry) }, { "Note put back" })
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { inner ->
        LazyColumn(Modifier.fillMaxSize().padding(inner).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item { TextButton(onClick = onBack, Modifier.feedbackTarget("Back to all articles")) { Text("← All articles") } }
            val current = item
            problem?.let { p -> item { Text(p, color = MaterialTheme.colorScheme.error) } }
            if (current == null) {
                if (problem == null) item { Text(if (loaded) "This article is no longer in your folder." else "…") }
                return@LazyColumn
            }
            val a = current.article
            item {
                Column(Modifier.feedbackTarget("Article header"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(a.displayTitle, style = MaterialTheme.typography.headlineSmall)
                    Text("${a.publication ?: a.sourceApp} · ${a.firstCaptured.format(DAY)}", style = MaterialTheme.typography.bodySmall)
                    Button(onClick = { Opener.article(context, a) }, Modifier.feedbackTarget("Open button")) { Text(if (a.url != null) "Open article" else "Open ${a.sourceApp}") }
                }
            }
            // A sync conflict Margin could not settle alone: one choice per part both devices changed.
            open.forEach { o ->
                o.choices.forEach { choice ->
                    item(key = "choice-${o.copyPath}-${choice.captureId}") {
                        ConflictChoice(choice, Modifier.feedbackTarget("Sync conflict choice")) { useCopy ->
                            margin.io.execute {
                                val done = try {
                                    margin.merger.choose(o, choice, useCopy)
                                } catch (e: Exception) {
                                    Log.e("Margin", "article screen: choice not written: ${e.brief()}")
                                    false
                                }
                                main.post {
                                    version++
                                    if (!done) scope.launch { snackbar.showSnackbar("The note changed meanwhile; choose again.") }
                                }
                            }
                        }
                    }
                }
            }
            if (open.isEmpty() && current.otherCopies.isNotEmpty()) item {
                val files = (listOf(a.notePath) + current.otherCopies).joinToString("\n") { "• $it" }
                Text("Sync conflict: this article is in ${current.otherCopies.size + 1} files. Margin shows the first one listed, the one with the latest note; Edit, Move and Delete change only that file.\n$files\n" +
                    "Open them in Obsidian, keep what you want, and delete the extra files.",
                    color = MaterialTheme.colorScheme.error)
            }
            // Keyed by place too: a note copied in Obsidian can hold the same capture twice (Margin then leaves it alone).
            itemsIndexed(a.captures, key = { i, c -> "${c.id}-$i" }) { _, c ->
                CaptureItem(a, c, margin.root, onScreenshot = { full = it }, onEdit = { editingId = c.id; draft = null },
                    onMove = { movingId = c.id }, onDelete = {
                    act({ margin.editor.delete(a.notePath, c.id) }, { "Note deleted" }, ::undoDelete)
                })
            }
        }
    }
    full?.let { FullScreenshot(it) { full = null } }
    val captures = item?.article?.captures.orEmpty()
    captures.firstOrNull { it.id == editingId }?.let { c ->
        EditDialog(draft ?: c.text, onDismiss = { editingId = null; draft = null }) { text ->
            editingId = null
            // Saved only if the note still has the text you started from; otherwise the dialog comes back with yours.
            act({ margin.editor.editText(notePath, c.id, text, original = c.text) }, { draft = null; "Saved ✓" },
                onGone = { draft = text; editingId = c.id })
        }
    }
    captures.firstOrNull { it.id == movingId }?.let { c ->
        MoveDialog(c, others, onDismiss = { movingId = null }) { target ->
            movingId = null
            val leaving = item?.article?.captures?.size == 1
            if (target == null) {
                act({ margin.editor.moveToNewArticle(notePath, c.id) }, { if (leaving) { onBack(); null } else "Moved to a new article" })
            } else {
                act({ margin.editor.move(notePath, c.id, target.article.notePath) },
                    { if (leaving) { onBack(); null } else "Moved to ${target.article.displayTitle}" })
            }
        }
    }
}

@Composable
private fun CaptureItem(
    a: ArticleView, c: CaptureView, root: Path,
    onScreenshot: (Path) -> Unit, onEdit: () -> Unit, onMove: () -> Unit, onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val time = if (c.at.toLocalDate() == a.firstCaptured.toLocalDate()) c.at.format(TIME) else c.at.format(DAY_TIME)
    Column(Modifier.feedbackTarget("Note $time"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (c.at.toLocalDate() == a.firstCaptured.toLocalDate()) c.at.format(TIME) else c.at.format(DAY_TIME),
            style = MaterialTheme.typography.labelLarge)
        if (c.text.isNotEmpty()) Text(c.text, Modifier.feedbackTarget("Note text"), style = MaterialTheme.typography.bodyLarge)
        c.spotUrl?.let { url -> TextButton(onClick = { Opener.link(context, url) }, Modifier.feedbackTarget("Open at this spot")) { Text("Open at this spot") } }
        c.screenshots.forEach { name ->
            val file = root.resolve(a.folder).resolve(name)
            Screenshot(file, 540, Modifier.fillMaxWidth().heightIn(max = 360.dp).feedbackTarget("Screenshot").clickable { onScreenshot(file) })
        }
        c.quote?.let { Text(it, Modifier.feedbackTarget("Quote"), style = MaterialTheme.typography.bodyMedium, fontStyle = FontStyle.Italic) }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = onEdit, Modifier.feedbackTarget("Edit button")) { Text("Edit") }
            TextButton(onClick = onMove, Modifier.feedbackTarget("Move button")) { Text("Move") }
            TextButton(onClick = onDelete, Modifier.feedbackTarget("Delete button")) { Text("Delete") }
        }
        HorizontalDivider()
    }
}

/** The screenshot as large as the screen; a tap or back closes it. */
@Composable
private fun FullScreenshot(file: Path, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black).clickable(onClick = onClose)) {
            Screenshot(file, 1080, Modifier.fillMaxSize())
        }
    }
}

/**
 * One part of a note that phone and laptop changed differently before they synced. The
 * newer version is the one Syncthing kept under the note's own name; the older is its conflict copy.
 */
@Composable
private fun ConflictChoice(choice: app.margin.core.SyncMerge.Choice, modifier: Modifier, onChoose: (useCopy: Boolean) -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            if (choice.captureId == null) "Sync conflict: your text above the notes was changed on two devices. Which one should stay?"
            else "Sync conflict: this note was changed on two devices. Which one should stay?",
            color = MaterialTheme.colorScheme.error,
        )
        Text("Newer version", style = MaterialTheme.typography.labelLarge)
        Text(choice.main.ifEmpty { "(empty)" }, style = MaterialTheme.typography.bodyMedium)
        Button(onClick = { onChoose(false) }) { Text("Keep the newer") }
        Text("Older version", style = MaterialTheme.typography.labelLarge)
        Text(choice.copy.ifEmpty { "(empty)" }, style = MaterialTheme.typography.bodyMedium)
        Button(onClick = { onChoose(true) }) { Text("Keep the older") }
        HorizontalDivider()
    }
}
