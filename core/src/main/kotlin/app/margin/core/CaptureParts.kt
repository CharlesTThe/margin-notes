package app.margin.core

/** What a line of a capture block is (PRD, Data model): Margin's own lines, or yours. */
enum class Part { HEADING, MARKER, SPOT, SCREENSHOT, QUOTE, BLANK, TEXT }

object CaptureParts {
    private val MARKER = Regex("^<!-- capture: \\S+ at \\S+ -->$")
    private val IMAGE = Regex("^!\\[[^\\]]*]\\(([^)\\s]+)\\)$")
    private val SPOT = Regex("^\\[${CaptureBlock.SPOT_LABEL}]\\(\\S+\\)$")

    /**
     * One [Part] per line of [block]. Everything that is not Margin's own is yours: your text, your headings. Lines
     * you type that start with `>`, or that are image links, count as Margin's quote and screenshots.
     */
    fun of(block: CaptureBlock): List<Part> = block.lines.mapIndexed { i, raw ->
        val line = Lines.content(raw).trim()
        when {
            i == 0 && line.startsWith("#") -> Part.HEADING
            MARKER.matches(line) -> Part.MARKER
            SPOT.matches(line) -> Part.SPOT
            IMAGE.matches(line) -> Part.SCREENSHOT
            line.startsWith(">") -> Part.QUOTE
            line.isEmpty() -> Part.BLANK
            else -> Part.TEXT
        }
    }

    /** The file an image line points at, such as `083241-6D0F.png`. */
    fun imageOf(line: String): String? = IMAGE.find(Lines.content(line).trim())?.groupValues?.get(1)

    /** A picture in the article's own folder: not a link, not a path elsewhere, not hidden. */
    fun isLocal(name: String): Boolean = '/' !in name && '\\' !in name && ':' !in name && !name.startsWith(".")

    /** [imageOf], only when it is a file in the article's own folder. */
    fun localImageOf(line: String): String? = imageOf(line)?.takeIf(::isLocal)

    fun isMarker(line: String): Boolean = MARKER.matches(line.trim())
}
