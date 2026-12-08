package app.margin.core

import kotlin.test.Test
import kotlin.test.assertEquals

class MarginFormatTest {
    @Test
    fun currentFormatVersionIsOne() {
        // PRD, Data model: frontmatter carries margin_format: 1
        assertEquals(1, MarginFormat.CURRENT_VERSION)
    }

    @Test
    fun frontmatterKeyMatchesThePrd() {
        assertEquals("margin_format", MarginFormat.FRONTMATTER_KEY)
    }
}
