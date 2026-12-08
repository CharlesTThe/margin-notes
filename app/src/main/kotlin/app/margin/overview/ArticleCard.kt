package app.margin.overview

import app.margin.feedback.feedbackTarget
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.margin.core.OverviewItem
import java.nio.file.Path
import java.time.format.DateTimeFormatter

private val DAY = DateTimeFormatter.ofPattern("d MMM")

/**
 * One article in the list: title, where from, when, how many notes, the start of the latest note, the newest
 * screenshot, and a warning when sync left extra copies.
 */
@Composable
fun ArticleCard(item: OverviewItem, root: Path, onOpen: () -> Unit) {
    val a = item.article
    val latest = a.captures.lastOrNull()
    val shot = a.captures.lastOrNull { it.screenshots.isNotEmpty() }?.screenshots?.first()
    val n = a.captures.size
    Row(Modifier.fillMaxWidth().feedbackTarget("Article card: ${a.displayTitle}").clickable(onClick = onOpen), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(a.displayTitle, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("${a.publication ?: a.sourceApp} · ${a.lastCaptured.format(DAY)} · $n ${if (n == 1) "note" else "notes"}",
                style = MaterialTheme.typography.bodySmall)
            latest?.text?.takeIf { it.isNotEmpty() }?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (item.otherCopies.isNotEmpty()) {
                Text("Sync conflict: ${item.otherCopies.size + 1} versions", color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        shot?.let { Screenshot(root.resolve(a.folder).resolve(it), 240, Modifier.width(64.dp).height(112.dp).feedbackTarget("Card screenshot"), ContentScale.Crop) }
    }
}
