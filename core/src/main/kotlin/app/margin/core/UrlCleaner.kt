package app.margin.core

import java.net.URI

/**
 * A web link in its two forms: [article] identifies the article (tracking codes and `#…` part removed) and is what
 * grouping matches on; [spot] is the same link with its `#…` part kept, pointing at one place in the article,
 * or null when the link has no `#…` part.
 */
data class CleanUrl(val article: String, val spot: String?)

/** Removes tracking codes from links, so the same article always has the same URL. */
object UrlCleaner {
    private val trackingNames = setOf("fbclid", "gclid", "dclid", "msclkid", "yclid", "igshid", "mc_cid", "mc_eid", "_ga", "_gl", "trk", "trackingid", "lipi", "si", "ref_src", "ref_url")

    private fun isTracking(name: String): Boolean {
        val lower = name.lowercase()
        return lower.startsWith("utm_") || lower in trackingNames
    }

    /** Both forms of a web link, or null when [url] is blank or not an http(s) link (such as a bare `#comments`). */
    fun parse(url: String?): CleanUrl? {
        if (url.isNullOrBlank()) return null
        val uri = try { URI(url.trim()) } catch (e: Exception) { return null }
        if (uri.scheme?.lowercase() !in setOf("http", "https") || uri.rawAuthority == null) return null
        val kept = uri.rawQuery?.split('&')?.filter { it.isNotEmpty() && !isTracking(it.substringBefore('=')) }.orEmpty()
        val query = if (kept.isEmpty()) "" else "?" + kept.joinToString("&")
        val article = "${uri.scheme.lowercase()}://${uri.rawAuthority.lowercase()}${uri.rawPath ?: ""}$query"
        val spot = uri.rawFragment?.takeIf { it.isNotEmpty() }?.let { "$article#$it" }
        return CleanUrl(article, spot)
    }

    /**
     * The link exactly as Margin may open it, or null: only an http(s) link with a host name is opened from a note, because
     * a note can be changed on another device or arrive through sync, and a link of another kind (tel:, content:, an app's
     * own scheme) would go to whatever app claims it. Returns the trimmed link, so what was checked is what gets opened.
     */
    fun webLink(url: String?): String? {
        if (parse(url) == null) return null
        val trimmed = url!!.trim()
        val hostAndPort = URI(trimmed).rawAuthority.substringAfterLast('@')
        val host = if (hostAndPort.startsWith("[")) hostAndPort.substringBefore(']') else hostAndPort.substringBefore(':')
        return trimmed.takeIf { host.isNotEmpty() }
    }

    /** True when [webLink] would open [url]. */
    fun isWebLink(url: String?): Boolean = webLink(url) != null

    /** The article form of a link, or the input unchanged if it is not a web link. */
    fun clean(url: String): String = parse(url)?.article ?: url.trim()
}
