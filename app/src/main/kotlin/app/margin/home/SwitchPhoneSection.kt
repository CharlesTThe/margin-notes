package app.margin.home

import app.margin.feedback.feedbackTarget
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * "Before you switch or reset this phone": Margin keeps no Google backup, so notes still
 * waiting, and notes Syncthing has not yet copied to the laptop, would be lost with the phone. Folded shut by default.
 */
fun LazyListScope.switchPhoneSection(waiting: Int, show: Boolean, onShow: (Boolean) -> Unit) {
    item(key = "switch-toggle") {
        TextButton(onClick = { onShow(!show) }, Modifier.feedbackTarget("Before you switch phones")) {
            Text(if (show) "Hide: before you switch or reset this phone" else "Before you switch or reset this phone")
        }
    }
    if (show) item(key = "switch-steps") {
        Column(Modifier.feedbackTarget("Switch phone steps"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Margin keeps no backup of its own, so check these first:", style = MaterialTheme.typography.bodyMedium)
            Text(
                if (waiting == 0) "1. Nothing is waiting on this phone. ✓"
                else "1. $waiting ${if (waiting == 1) "note is" else "notes are"} still waiting to reach your folder. Fix that first (see above).",
                style = MaterialTheme.typography.bodySmall,
            )
            Text("2. Open Syncthing-Fork with your laptop on, and wait until the Margin folder says Up to Date.", style = MaterialTheme.typography.bodySmall)
            Text("3. On the laptop, check that today's notes are in the Margin folder in OneDrive.", style = MaterialTheme.typography.bodySmall)
            Text("4. Then switch or reset. Recently deleted notes stay behind on this phone.", style = MaterialTheme.typography.bodySmall)
        }
    }
}
