package app.margin.overview

import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import android.util.Log
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.file.Path

/** Screenshots scaled down to the size they are shown at, and kept in memory while Margin runs (up to 32 MB). */
object Thumbnails {
    private val cache = object : LruCache<String, Bitmap>(32 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    /** At least [widthPx] wide (under twice that), or the file's own size if smaller; null when it cannot be read. Call off the main thread. */
    fun load(file: Path, widthPx: Int): Bitmap? {
        val key = "$file@$widthPx"
        cache.get(key)?.let { return it }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.toString(), bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= widthPx) sample *= 2
        val bitmap = BitmapFactory.decodeFile(file.toString(), BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        cache.put(key, bitmap)
        return bitmap
    }
}

/** A screenshot from the notes folder; nothing while loading, and its name when the file is missing or unreadable. */
@Composable
fun Screenshot(file: Path, widthPx: Int, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Fit) {
    // first: the attempt is over; second: the picture, null when it could not be read.
    val state by produceState<Pair<Boolean, Bitmap?>>(false to null, file, widthPx) {
        value = true to withContext(Dispatchers.IO) {
            try { Thumbnails.load(file, widthPx) } catch (e: Exception) { Log.w("Margin", "a screenshot could not be read (${e.javaClass.simpleName})"); null }
        }
    }
    val (loaded, bitmap) = state
    when {
        bitmap != null -> Image(bitmap.asImageBitmap(), contentDescription = "Screenshot", modifier = modifier, contentScale = contentScale)
        loaded -> Text("Screenshot not found: ${file.fileName}", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error)
    }
}
