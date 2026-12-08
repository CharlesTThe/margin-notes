package app.margin.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UrlCleanerTest {
    @Test
    fun removesUtmCodes() {
        assertEquals(
            "https://www.volkskrant.nl/nieuws/artikel~b1234/",
            UrlCleaner.clean("https://www.volkskrant.nl/nieuws/artikel~b1234/?utm_source=nieuwsbrief&utm_medium=email"),
        )
    }

    @Test
    fun keepsParametersThatAreNotTracking() {
        assertEquals("https://example.com/search?q=netcongestie", UrlCleaner.clean("https://example.com/search?q=netcongestie&fbclid=abc"))
    }

    @Test
    fun removesLinkedInTrackingAndTheFragment() {
        assertEquals(
            "https://www.linkedin.com/posts/someone_activity-123",
            UrlCleaner.clean("https://www.linkedin.com/posts/someone_activity-123?trk=public_post&lipi=xyz#comments"),
        )
    }

    @Test
    fun lowercasesSchemeAndHostButNotPath() {
        assertEquals("https://nos.nl/Artikel/1", UrlCleaner.clean("HTTPS://NOS.nl/Artikel/1"))
    }

    @Test
    fun leavesNonWebLinksAlone() {
        assertEquals("mailto:someone@example.com", UrlCleaner.clean("mailto:someone@example.com"))
    }

    @Test
    fun theSpotLinkKeepsTheFragmentButNotTheTracking() {
        assertEquals(
            CleanUrl("https://www.volkskrant.nl/a~b1/", "https://www.volkskrant.nl/a~b1/#reactie-3"),
            UrlCleaner.parse("https://www.volkskrant.nl/a~b1/?utm_source=x#reactie-3"),
        )
    }

    @Test
    fun aLinkWithoutFragmentHasNoSpotLink() {
        assertEquals(CleanUrl("https://nos.nl/artikel/1", null), UrlCleaner.parse("https://nos.nl/artikel/1?utm_medium=app"))
        assertEquals(CleanUrl("https://nos.nl/artikel/1", null), UrlCleaner.parse("https://nos.nl/artikel/1#"))
    }

    @Test
    fun aFragmentOnlyLinkIsNotAWebLink() {
        assertNull(UrlCleaner.parse("#comments"))
        assertNull(UrlCleaner.parse("   "))
        assertNull(UrlCleaner.parse(null))
    }

    /** Only web links are opened from a note, which may have been changed on the laptop. */
    @Test
    fun onlyWebLinksMayBeOpened() {
        assertTrue(UrlCleaner.isWebLink("https://www.volkskrant.nl/a#alinea-12"))
        assertTrue(UrlCleaner.isWebLink("HTTP://nos.nl/artikel/1"))
        listOf("tel:+31612345678", "content://media/external/1", "file:///sdcard/x", "intent://x#Intent;end",
            "javascript:alert(1)", "market://details?id=x", "https:/no-host", "", "  ",
            "data:text/html,<script>x</script>", "javascript://example.com/%0Aalert(1)", "JavaScript:alert(1)",
            "https://", "https:///path", "http:", "ftp://x.nl", "//nos.nl/a", "http://:80/a", "http://user@:80/a").forEach {
            assertFalse(UrlCleaner.isWebLink(it), it)
        }
        assertFalse(UrlCleaner.isWebLink(null))
        // A user name before the host is still an ordinary web link; the browser shows the real host.
        assertTrue(UrlCleaner.isWebLink("https://user@example.com/x"))
        assertTrue(UrlCleaner.isWebLink("http://[::1]:8080/a"))
    }

    @Test
    fun theLinkOpenedIsTheLinkChecked() {
        assertEquals("https://nos.nl/a#b", UrlCleaner.webLink("  https://nos.nl/a#b  "))
        assertEquals(null, UrlCleaner.webLink(" tel:+31612345678"))
    }
}
