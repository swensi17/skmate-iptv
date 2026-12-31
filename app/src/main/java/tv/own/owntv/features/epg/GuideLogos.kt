package tv.own.owntv.features.epg

import android.util.LruCache
import coil3.PlatformContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tv.own.owntv.ui.components.LogoPicture
import tv.own.owntv.ui.components.loadLogo

/** The logos of the rows on screen and of those just passed. */
internal class GuideLogos(context: PlatformContext, scope: CoroutineScope, onReady: () -> Unit) {
    private val ready = LruCache<String, LogoPicture>(KEPT)
    private val reader = AheadReader<String>(
        scope,
        isKnown = { ready[it] != null },
        read = { url ->
            val logo = withContext(Dispatchers.Default) { loadLogo(context, url) }
            ready.put(url, logo)
            true
        },
        onRead = onReady,
    )

    /** Null while it is on its way. */
    fun of(url: String?): LogoPicture? = if (url.isNullOrBlank()) None else ready[url]

    fun want(urls: List<String>) = reader.want(urls, AT_ONCE)

    private companion object {
        /** A few screens of them: each is up to a hundred kilobytes. */
        const val KEPT = 64
        const val AT_ONCE = 4
        val None = LogoPicture()
    }
}
