package app.margin.core

/** Splits text into lines that keep their own line ending, so a file can be put back together byte for byte. */
internal object Lines {
    fun split(text: String): List<String> {
        val out = mutableListOf<String>()
        var start = 0
        for (i in text.indices) {
            if (text[i] == '\n') {
                out.add(text.substring(start, i + 1))
                start = i + 1
            }
        }
        if (start < text.length) out.add(text.substring(start))
        return out
    }

    /** The line without its ending. */
    fun content(line: String): String = line.removeSuffix("\n").removeSuffix("\r")

    /** Windows line endings if the text uses them anywhere, otherwise plain newlines. */
    fun newlineOf(text: String): String = if (text.contains("\r\n")) "\r\n" else "\n"
}
