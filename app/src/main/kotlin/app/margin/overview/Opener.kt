package app.margin.overview

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import android.widget.Toast
import app.margin.core.ArticleView
import app.margin.core.UrlCleaner

/** Opens an article, or a spot in it, from the article screen. */
object Opener {
    /** Its link; without one, the app it came from. */
    fun article(context: Context, a: ArticleView) {
        a.url?.let { return link(context, it) }
        val launch = context.packageManager.getLaunchIntentForPackage(a.sourcePackage)
        if (launch == null) Toast.makeText(context, "${a.sourceApp} is not on this phone", Toast.LENGTH_LONG).show()
        else context.startActivity(launch)
    }

    /**
     * Opens web links only. A note may have been changed on the laptop or arrive through sync, so a link of another kind
     * (tel:, content:, an app's own scheme) is not handed to whatever app claims it.
     */
    fun link(context: Context, url: String) {
        val checked = UrlCleaner.webLink(url)
        if (checked == null) {
            Toast.makeText(context, "Not a web link, so Margin does not open it", Toast.LENGTH_LONG).show()
            return
        }
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, checked.toUri()))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, "No app on this phone opens this link", Toast.LENGTH_LONG).show()
        }
    }
}
