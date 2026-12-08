package app.margin.core

/**
 * The YAML header of a note, kept as the exact lines found in the file.
 * Margin reads simple `key: value` fields and replaces only the lines of fields it owns,
 * so anything you add or reformat in Obsidian is written back untouched.
 */
class Frontmatter internal constructor(val lines: List<String>, private val newline: String) {

    private fun indexOf(key: String): Int = lines.indexOfFirst { keyOf(it) == key }

    /** Lines after a key that belong to it, such as `  - tag` items of a list. */
    private fun continuationCount(index: Int): Int {
        var n = 0
        while (index + 1 + n < lines.size && isContinuation(lines[index + 1 + n])) n++
        return n
    }

    /** The field's value with quotes removed, "" when empty, null when the field is absent. */
    fun get(key: String): String? {
        val i = indexOf(key)
        if (i < 0) return null
        return unquote(Lines.content(lines[i]).substringAfter(':').trim())
    }

    /** A list field, written either as `[a, b]` or as `- a` lines below the key. */
    fun list(key: String): List<String> {
        val i = indexOf(key)
        if (i < 0) return emptyList()
        val inline = Lines.content(lines[i]).substringAfter(':').trim()
        if (inline.startsWith("[") && inline.endsWith("]")) {
            return inline.substring(1, inline.length - 1).split(',').map { unquote(it.trim()) }.filter { it.isNotEmpty() }
        }
        return (1..continuationCount(i)).map { Lines.content(lines[i + it]).trim() }
            .filter { it.startsWith("-") }.map { unquote(it.removePrefix("-").trim()) }
    }

    /** A copy with this text field set; an absent field is added at the end. */
    fun with(key: String, value: String): Frontmatter =
        withLine(key, (if (value.isEmpty()) "$key:" else "$key: ${quote(value)}") + newline)

    /** A copy with this number field set, written without quotes. */
    fun with(key: String, value: Int): Frontmatter = withLine(key, "$key: $value$newline")

    /** Every key, in file order. */
    fun keys(): List<String> = lines.mapNotNull { keyOf(it) }

    /** The key's line and the lines that belong to it, without line endings; null when the key is absent. */
    fun entry(key: String): List<String>? {
        val i = indexOf(key)
        if (i < 0) return null
        return (0..continuationCount(i)).map { Lines.content(lines[i + it]) }
    }

    /** A copy with the key's lines replaced by [entry] (as [entry] returns them), or the key removed when null. */
    fun withEntry(key: String, entry: List<String>?): Frontmatter {
        val i = indexOf(key)
        val result = lines.toMutableList()
        val at = if (i < 0) result.size else i
        if (i >= 0) repeat(continuationCount(i) + 1) { result.removeAt(i) }
        if (entry != null) result.addAll(at, entry.map { it + newline })
        return Frontmatter(result, newline)
    }

    /** A copy with a list field written inline, such as `tags: [economy, housing]`. */
    fun withList(key: String, values: List<String>): Frontmatter =
        withLine(key, "$key: [${values.joinToString(", ") { quote(it) }}]$newline")

    private fun withLine(key: String, line: String): Frontmatter {
        val i = indexOf(key)
        if (i < 0) return Frontmatter(lines + line, newline)
        val result = lines.toMutableList()
        repeat(continuationCount(i) + 1) { result.removeAt(i) }
        result.add(i, line)
        return Frontmatter(result, newline)
    }

    companion object {
        private val KEY = Regex("^([A-Za-z0-9_-]+):(\\s.*)?$")
        private val NUMBER = Regex("^[-+]?[0-9][0-9_.]*$")
        private val SPECIAL_WORDS = setOf("true", "false", "yes", "no", "on", "off", "null", "~")

        internal fun keyOf(line: String): String? = KEY.find(Lines.content(line))?.groupValues?.get(1)

        private fun isContinuation(line: String): Boolean {
            val c = Lines.content(line)
            return c.isNotEmpty() && (c[0] == ' ' || c[0] == '\t' || c.startsWith("- "))
        }

        /**
         * Quotes a value only when YAML would otherwise misread it. Line breaks become spaces first:
         * a header field is one line, and a line reading `---` inside a title would end the header early.
         */
        fun quote(raw: String): String {
            val value = raw.replace(Regex("[\r\n]+"), " ")
            if (value.isEmpty()) return "\"\""
            val needs = value != value.trim() ||
                value.first() in "[]{}#&*!|>'\"%@`,?" ||
                value.startsWith("- ") || value.contains(": ") || value.contains(" #") || value.endsWith(":") ||
                value.lowercase() in SPECIAL_WORDS || NUMBER.matches(value)
            if (!needs) return value
            return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        }

        fun unquote(raw: String): String = when {
            raw.length >= 2 && raw.startsWith("\"") && raw.endsWith("\"") ->
                raw.substring(1, raw.length - 1).replace("\\\"", "\"").replace("\\\\", "\\")
            raw.length >= 2 && raw.startsWith("'") && raw.endsWith("'") ->
                raw.substring(1, raw.length - 1).replace("''", "'")
            else -> raw
        }
    }
}
