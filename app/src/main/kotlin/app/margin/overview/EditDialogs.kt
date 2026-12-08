package app.margin.overview

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.margin.core.CaptureView
import app.margin.core.OverviewItem
import java.time.Duration
import java.time.format.DateTimeFormatter

private val WHEN = DateTimeFormatter.ofPattern("d MMM HH:mm")

/** Your text of one note, to change; its screenshot, link and quote stay as they are. */
@Composable
fun EditDialog(text: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var value by rememberSaveable(text) { mutableStateOf(text) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit note") },
        text = { OutlinedTextField(value, { value = it }, Modifier.fillMaxWidth().heightIn(min = 120.dp)) },
        confirmButton = { TextButton(onClick = { onSave(value) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * Where to move a note: a new article of its own, or one of the others, those read closest in time to the note first,
 * because a note in the wrong article usually belongs to one read just before or after.
 * [onChoose] gets null for a new article.
 */
@Composable
fun MoveDialog(note: CaptureView, articles: List<OverviewItem>, onDismiss: () -> Unit, onChoose: (OverviewItem?) -> Unit) {
    val nearest = articles.sortedBy { o ->
        val a = o.article
        when {
            note.at.isBefore(a.firstCaptured) -> Duration.between(note.at, a.firstCaptured)
            note.at.isAfter(a.lastCaptured) -> Duration.between(a.lastCaptured, note.at)
            else -> Duration.ZERO
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move this note to") },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                item { Choice("A new article of its own", "Named by this note's time and app") { onChoose(null) } }
                items(nearest, key = { it.article.notePath }) { o ->
                    val a = o.article
                    Choice(a.displayTitle, "${a.publication ?: a.sourceApp} · ${a.lastCaptured.format(WHEN)}") { onChoose(o) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun Choice(title: String, detail: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(detail, style = MaterialTheme.typography.bodySmall)
    }
    HorizontalDivider()
}
