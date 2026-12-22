package tv.own.owntv.ui.components

import android.os.SystemClock
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.size.Size
import tv.own.owntv.core.metadata.ProgrammeArt
import tv.own.owntv.core.metadata.TmdbPictureFallback

/**
 * Which posters can really be shown. A film can be found on TMDB while its picture cannot be loaded: some DNS
 * servers answer the picture host with 127.0.0.1. A poster therefore takes its place only once it is loaded, and
 * after [FAILS_TO_REST] failures in a row the network is not asked for [REST_MS].
 */
internal class PosterGate(private val now: () -> Long) {
    private val ready = object : LinkedHashMap<String, Unit>(KEPT, LOAD_FACTOR, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Unit>?) = size > KEPT
    }
    private var fails = 0
    private var restUntil = 0L

    /** The picture was loaded in this run, so it is on screen at once. */
    @Synchronized
    fun isReady(url: String): Boolean = ready[url] != null

    /** The picture host does not answer: only what is already on the device is shown. */
    @get:Synchronized
    val resting: Boolean get() = now() < restUntil

    @Synchronized
    fun loaded(url: String) {
        ready[url] = Unit
        fails = 0
        restUntil = 0L
    }

    @Synchronized
    fun failed() {
        fails++
        if (fails < FAILS_TO_REST) return
        fails = 0
        restUntil = now() + REST_MS
    }

    internal companion object {
        const val FAILS_TO_REST = 3
        const val REST_MS = 10 * 60_000L
        private const val KEPT = 300
        private const val LOAD_FACTOR = 0.75f
    }
}

internal val posterGate = PosterGate(SystemClock::elapsedRealtime)

/** What can be shown of art found earlier without waiting: all of it, its text alone, or nothing yet. */
internal fun PosterGate.atOnce(art: ProgrammeArt): ProgrammeArt? = when {
    art.posterUrl?.let(::isReady) == true -> art
    resting -> art.copy(posterUrl = null)
    else -> null
}

/** Looks once whether TMDB's pictures can be shown here at all, and tells the settings screen. */
internal suspend fun checkTmdbPictures(context: PlatformContext) {
    val request = ImageRequest.Builder(context).data(TmdbPictureFallback.SAMPLE).size(Size.ORIGINAL)
        .memoryCachePolicy(CachePolicy.DISABLED).diskCachePolicy(CachePolicy.DISABLED).build()
    TmdbPictureFallback.setClosed(SingletonImageLoader.get(context).execute(request) !is SuccessResult)
}

/** Loads the poster at [url] into the image cache; false when it cannot be shown. */
internal suspend fun PosterGate.load(context: PlatformContext, url: String): Boolean {
    if (isReady(url)) return true
    val offline = resting
    val request = ImageRequest.Builder(context).data(url).size(Size.ORIGINAL)
        .networkCachePolicy(if (offline) CachePolicy.DISABLED else CachePolicy.ENABLED)
        .build()
    val shown = SingletonImageLoader.get(context).execute(request) is SuccessResult
    if (shown) loaded(url) else if (!offline) failed()
    return shown
}

/** The art when it has a poster to show, null otherwise: for places that are nothing without the picture. */
internal fun ProgrammeArt?.withPoster(): ProgrammeArt? = this?.takeIf { it.posterUrl != null }
