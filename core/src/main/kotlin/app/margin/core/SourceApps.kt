package app.margin.core

import java.net.URI

/**
 * How a source shows up: [app] is the app's name for `source_app`, [folderName] goes into the folder name
 * (slugged by [Naming.folderName]), [publication] fills `publication` when known.
 */
data class Source(val app: String, val folderName: String, val publication: String?)

object SourceApps {
    // News apps that often share no link, so their name is the best source Margin gets. Package names checked on
    // Google Play on 8 Dec 2026.
    private val KNOWN = mapOf(
        "nl.nos.app" to Source("NOS", "nos", "NOS"),
        "nl.sanomamedia.android.nu" to Source("NU.nl", "nu-nl", "NU.nl"),
        "nl.telegraaf" to Source("De Telegraaf", "telegraaf", "De Telegraaf"),
        "be.persgroep.android.news.mobilevk" to Source("de Volkskrant", "volkskrant", "de Volkskrant"),
        "com.twipemobile.nrc" to Source("NRC", "nrc", "NRC"),
        "be.persgroep.android.news.mobiletr" to Source("Trouw", "trouw", "Trouw"),
        "be.persgroep.android.news.mobilead" to Source("AD", "ad", "AD"),
        "be.persgroep.android.news.mobilepa" to Source("Het Parool", "parool", "Het Parool"),
        "nl.fdmg.fd" to Source("FD", "fd", "Het Financieele Dagblad"),
        "bbc.mobile.news.ww" to Source("BBC", "bbc", "BBC News"),
        "com.guardian" to Source("The Guardian", "guardian", "The Guardian"),
        "com.nytimes.android" to Source("NYTimes", "nytimes", "The New York Times"),
        "com.thomsonreuters.reuters" to Source("Reuters", "reuters", "Reuters"),
        "com.linkedin.android" to Source("LinkedIn", "linkedin", null),
        "com.android.chrome" to Source("Chrome", "chrome", null),
        "com.google.android.gm" to Source("Gmail", "gmail", null),
    )

    /** [label] is the name the phone shows for the app, if Margin could read it; [url] is the raw link, if any. */
    fun of(sourcePackage: String, label: String?, url: String?): Source {
        val host = UrlCleaner.parse(url)?.article
            ?.let { runCatching { URI(it).host }.getOrNull() }
            ?.removePrefix("www.")
        val known = KNOWN[sourcePackage]
        val app = known?.app ?: label?.trim()?.takeIf { it.isNotEmpty() } ?: sourcePackage.ifEmpty { "Unknown app" }
        return Source(app, host ?: known?.folderName ?: app, known?.publication ?: host)
    }
}
