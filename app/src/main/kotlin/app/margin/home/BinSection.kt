package app.margin.home

import app.margin.feedback.feedbackTarget
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.margin.core.BinEntry
import app.margin.core.CaptureParts
import app.margin.core.Part
import java.time.format.DateTimeFormatter

private val DAY = DateTimeFormatter.ofPattern("d MMM")

/** "Recently deleted": what Margin keeps 30 days after a delete, each with Restore. */
fun LazyListScope.binSection(entries: List<BinEntry>, show: Boolean, onShow: (Boolean) -> Unit, onRestore: (BinEntry) -> Unit) {
    if (entries.isEmpty()) return
    item(key = "bin-toggle") {
        TextButton(onClick = { onShow(!show) }, Modifier.feedbackTarget("Recently deleted")) { Text(if (show) "Hide recently deleted" else "Recently deleted (${entries.size})") }
    }
    if (show) items(entries, key = { "bin-${it.id}" }) { e ->
        Column(Modifier.feedbackTarget("Deleted note: ${e.articleTitle}"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("${e.articleTitle} · deleted ${e.deletedAt.format(DAY)}", style = MaterialTheme.typography.bodySmall)
            Text(firstLine(e), maxLines = 2, overflow = TextOverflow.Ellipsis)
            OutlinedButton(onClick = { onRestore(e) }, Modifier.feedbackTarget("Restore button")) { Text("Restore") }
        }
    }
}

/** The start of the deleted note's text, or what the entry is when it has none. */
private fun firstLine(e: BinEntry): String {
    val block = e.block ?: return "Empty article, left after a move"
    val parts = CaptureParts.of(block)
    return block.lines.indices.firstOrNull { parts[it] == Part.TEXT }?.let { block.lines[it].trim() } ?: "A note without text"
}
