package app.margin

/**
 * A short, path-free description of an error for the phone's log: its type and where it was thrown, e.g.
 * "NoSuchFileException at NoteWriter.append:42". The full message is left out on purpose, because file-system errors
 * put the file's path (and so a note's folder name, which holds an article title) in it, and other apps with log
 * access could read that.
 */
fun Throwable.brief(): String {
    val top = stackTrace.firstOrNull { it.className.startsWith("app.margin") } ?: stackTrace.firstOrNull()
    val where = top?.let { " at ${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }.orEmpty()
    val cause = cause?.let { " (caused by ${it.javaClass.simpleName})" }.orEmpty()
    return "${javaClass.simpleName}$where$cause"
}
