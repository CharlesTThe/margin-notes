package app.margin.core

class NoteChangedTooOftenException(path: String) : RuntimeException("$path kept changing while Margin tried to save; the capture stays in the outbox")
class NotAMarginNoteException(path: String) : RuntimeException("$path exists but has no Margin id")
class NoteBelongsToAnotherArticleException(path: String, expectedId: String, foundId: String) :
    RuntimeException("$path holds article $foundId, not $expectedId; the capture stays in the outbox")

/**
 * Adds a capture to an article's note safely: re-read the note just before changing it,
 * write the result under a temporary name, and swap it in only if the note's fingerprint is unchanged just before the swap
 * (best effort against other apps: see [FileNoteStore.replace]); otherwise start over.
 * [newArticle] describes the intended article; a note already at [notePath] must carry that article's id,
 * because two articles can get the same folder name (same day, app and title, or untitled in the same minute).
 */
class CaptureWriter(private val store: NoteStore, private val maxAttempts: Int = 5) {
    fun append(notePath: String, capture: NewCapture, newArticle: () -> NoteDocument) =
        // An earlier attempt may already have saved it.
        update(notePath, newArticle, alreadyDone = { doc -> doc.captures.any { it.id == capture.id } }) { it.withCapture(capture) }

    /** A link shared to Margin without a note: fills the article's empty `url` and `title`, adds no capture block. */
    fun fillLink(notePath: String, url: String?, title: String?, newArticle: () -> NoteDocument) =
        update(notePath, newArticle, alreadyDone = { false }) { it.withLink(url, title) }

    /**
     * Throws when a note exists at [notePath] that is not article [articleId]'s, so a caller can check before it puts
     * anything (such as a screenshot) into that folder.
     */
    fun checkOwner(notePath: String, articleId: String) {
        val stored = store.read(notePath) ?: return
        val doc = NoteDocument.parse(stored.text) ?: throw NotAMarginNoteException(notePath)
        if (doc.id != articleId) throw NoteBelongsToAnotherArticleException(notePath, articleId, doc.id)
    }

    private fun update(
        notePath: String,
        newArticle: () -> NoteDocument,
        alreadyDone: (NoteDocument) -> Boolean,
        change: (NoteDocument) -> NoteDocument,
    ) {
        repeat(maxAttempts) {
            val stored = store.read(notePath)
            val doc = if (stored == null) newArticle() else NoteDocument.parse(stored.text) ?: throw NotAMarginNoteException(notePath)
            if (stored != null) {
                val expected = newArticle().id
                if (doc.id != expected) throw NoteBelongsToAnotherArticleException(notePath, expected, doc.id)
            }
            if (alreadyDone(doc)) return
            val updated = change(doc).serialize()
            if (stored != null && updated == stored.text) return // nothing to change
            if (store.replace(notePath, updated, stored?.version)) return
        }
        throw NoteChangedTooOftenException(notePath)
    }
}
