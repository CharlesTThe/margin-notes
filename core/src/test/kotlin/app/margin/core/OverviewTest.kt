package app.margin.core

import java.time.OffsetDateTime
import kotlin.test.Test
import kotlin.test.assertEquals

class OverviewTest {
    private fun view(id: String, path: String, last: String) = ArticleView(
        id, path, null, null, "Chrome", "com.android.chrome", null,
        OffsetDateTime.parse("2026-11-14T08:00:00+01:00"), OffsetDateTime.parse(last), emptyList(), emptyList(),
    )

    @Test
    fun articlesAreNewestFirst() {
        val items = Overview.of(listOf(view("A", "a/a.md", "2026-11-14T08:00:00+01:00"), view("B", "b/b.md", "2026-11-14T09:00:00+01:00")))
        assertEquals(listOf("B", "A"), items.map { it.article.id })
    }

    @Test
    fun copiesFromASyncConflictBecomeOneItem() {
        val items = Overview.of(listOf(
            view("A", "a/a.md", "2026-11-14T08:00:00+01:00"),
            view("A", "a/a (conflict).md", "2026-11-14T08:30:00+01:00"),
        ))
        assertEquals(1, items.size)
        assertEquals("a/a (conflict).md", items.single().article.notePath)
        assertEquals(listOf("a/a.md"), items.single().otherCopies)
    }

    @Test
    fun aSyncthingConflictCopyNeverGoesInFrontOfItsNote() {
        val copy = "a/a.sync-conflict-20261119-095500-ABCDEFG.md"
        val items = Overview.of(listOf(
            view("A", "a/a.md", "2026-11-14T08:00:00+01:00"),
            view("A", copy, "2026-11-14T08:30:00+01:00"),
        ))
        assertEquals("a/a.md", items.single().article.notePath)
        assertEquals(listOf(copy), items.single().otherCopies)
    }
}
