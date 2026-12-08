package app.margin.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FrontmatterTest {
    private fun fm(vararg lines: String) = Frontmatter(lines.map { it + "\n" }, "\n")

    @Test
    fun readsPlainAndQuotedValues() {
        val f = fm("title: Example", "publication: \"de Volkskrant\"", "author: 'Jan ''t Hooft'", "published:")
        assertEquals("Example", f.get("title"))
        assertEquals("de Volkskrant", f.get("publication"))
        assertEquals("Jan 't Hooft", f.get("author"))
        assertEquals("", f.get("published"))
        assertNull(f.get("url"))
    }

    @Test
    fun readsTagsInBothListStyles() {
        assertEquals(listOf("lezen", "energie"), fm("tags: [lezen, energie]").list("tags"))
        assertEquals(listOf("lezen", "energie"), fm("tags:", "  - lezen", "  - energie").list("tags"))
        assertEquals(emptyList(), fm("tags: []").list("tags"))
    }

    @Test
    fun replacesOnlyTheLineOfTheFieldItSets() {
        val f = fm("id: X", "status: gelezen", "captures: 1", "tags:", "  - lezen").with("captures", 2)
        assertEquals(listOf("id: X\n", "status: gelezen\n", "captures: 2\n", "tags:\n", "  - lezen\n"), f.lines)
    }

    @Test
    fun quotesValuesYamlWouldMisread() {
        assertEquals("\"Kabinet: nieuw plan\"", Frontmatter.quote("Kabinet: nieuw plan"))
        assertEquals("\"1984\"", Frontmatter.quote("1984"))
        assertEquals("\"no\"", Frontmatter.quote("no"))
        assertEquals("2026-11-04T08:32:41+01:00", Frontmatter.quote("2026-11-04T08:32:41+01:00"))
        assertEquals("https://example.com/a?b=c", Frontmatter.quote("https://example.com/a?b=c"))
    }

    @Test
    fun quotedValueReadsBackAsWritten() {
        val f = fm("title:").with("title", "Wat \"echt\" telt: een #analyse")
        assertEquals("Wat \"echt\" telt: een #analyse", f.get("title"))
    }
}
