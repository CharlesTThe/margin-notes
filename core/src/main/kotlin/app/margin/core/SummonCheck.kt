package app.margin.core

/** What one summon brought: whether it came from Share to Margin, how long the bar was open, and what Android handed over. */
data class SummonReport(val shared: Boolean, val openMillis: Long, val gotText: Boolean, val gotScreenshot: Boolean)

/** Catches the assistant's screen switches being off, also when Margin cannot read them. */
object SummonCheck {
    /** Android hands over text and screenshot within about half a second (seen on a test phone); 2 seconds leaves room. */
    const val WAIT_MILLIS = 2000L

    /** True when nothing arrived, false when something did, null when this summon says nothing either way. */
    fun cameEmpty(r: SummonReport): Boolean? = when {
        r.shared -> null // a shared link opens the bar without screen content on purpose
        r.gotText || r.gotScreenshot -> false
        r.openMillis < WAIT_MILLIS -> null
        else -> true
    }
}
