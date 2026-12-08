package app.margin.core

import kotlin.test.Test
import kotlin.test.assertEquals

class SourceAppsTest {
    @Test
    fun volkskrantGetsItsNewspaperName() {
        assertEquals(
            Source("de Volkskrant", "volkskrant", "de Volkskrant"),
            SourceApps.of("be.persgroep.android.news.mobilevk", "Volkskrant", null),
        )
    }

    @Test
    fun aBrowserUsesTheWebsite() {
        assertEquals(
            Source("Chrome", "nos.nl", "nos.nl"),
            SourceApps.of("com.android.chrome", "Chrome", "https://WWW.nos.nl/artikel/1?utm_source=x#top"),
        )
    }

    @Test
    fun anUnknownAppUsesTheNameThePhoneShows() {
        assertEquals(Source("Reader Pro", "Reader Pro", null), SourceApps.of("com.example.reader", " Reader Pro ", null))
    }

    @Test
    fun noAppAtAll() {
        assertEquals(Source("Unknown app", "Unknown app", null), SourceApps.of("", null, null))
    }
}
