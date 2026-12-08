package app.margin.home

import app.margin.feedback.feedbackTarget
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.margin.core.Check
import app.margin.core.SetupChecklist
import app.margin.core.Status
import app.margin.core.Row as CheckRow

/** The checklist as items of the home screen's list: what needs you first, the rest behind "Show all". */
fun LazyListScope.setupSection(
    rows: List<CheckRow>,
    showAll: Boolean,
    onShowAll: (Boolean) -> Unit,
    onFix: (CheckRow) -> Unit,
    onTick: (Check, Boolean) -> Unit,
) {
    val attention = rows.filter { it.status == Status.FIX || it.status == Status.CONFIRM }
    val rest = rows.filter { it !in attention }
    item(key = "setup-title") {
        val n = SetupChecklist.needsYou(rows)
        Text(if (n == 0) "Setup: all good" else "Setup: $n to look at", Modifier.feedbackTarget("Setup status"), style = MaterialTheme.typography.titleMedium)
    }
    items(attention, key = { "setup-${it.check}" }) { SetupRow(it, onFix, onTick) }
    item(key = "setup-toggle") {
        TextButton(onClick = { onShowAll(!showAll) }, Modifier.feedbackTarget("Show all checks")) { Text(if (showAll) "Hide the other checks" else "Show all ${rest.size} other checks") }
    }
    if (showAll) items(rest, key = { "setup-${it.check}" }) { SetupRow(it, onFix, onTick) }
}

@Composable
private fun SetupRow(row: CheckRow, onFix: (CheckRow) -> Unit, onTick: (Check, Boolean) -> Unit) {
    val mark = when (row.status) {
        Status.OK -> "✓"
        Status.FIX -> "!"
        Status.CONFIRM -> "?"
        Status.LATER -> "–"
    }
    val colour = if (row.status == Status.FIX) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Column(Modifier.feedbackTarget("Setup row: ${row.title}"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("$mark  ${row.title}", style = MaterialTheme.typography.bodyLarge, color = colour)
        Text(row.detail, style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (row.status) {
                Status.FIX -> Button(onClick = { onFix(row) }) { Text(row.fix) }
                Status.CONFIRM -> {
                    OutlinedButton(onClick = { onFix(row) }) { Text(row.fix) }
                    Button(onClick = { onTick(row.check, true) }) { Text("Done") }
                }
                Status.LATER -> OutlinedButton(onClick = { onFix(row) }) { Text(row.fix) }
                Status.OK -> if (row.detail == SetupChecklist.TICKED) TextButton(onClick = { onTick(row.check, false) }) { Text("Undo") }
            }
        }
    }
}
