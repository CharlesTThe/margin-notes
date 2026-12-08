package app.margin.core

data class Notice(val title: String, val text: String)

/** The words of the notification for notes kept on the phone that have not reached Documents/Margin. */
object WaitingNotice {
    fun of(waiting: List<SaveResult.Waiting>): Notice? {
        if (waiting.isEmpty()) return null
        val n = waiting.size
        val count = if (n == 1) "1 note is waiting" else "$n notes are waiting"
        val reasons = waiting.map { it.reason }.distinct().joinToString("; ")
        return Notice("Saved on phone, not yet in your folder", "$count: $reasons. Margin keeps trying.")
    }
}
