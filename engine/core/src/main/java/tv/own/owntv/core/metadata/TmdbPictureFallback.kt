package tv.own.owntv.core.metadata

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * TMDB's pictures where TMDB's picture server is closed: some DNS servers answer 127.0.0.1 for it, in Russia above all.
 * The same picture is then asked from SkMate's own server, which keeps them on its disk. The straight way goes first,
 * so only those who need the server load it; once it failed while the server answered, the server goes first for a day.
 * Every other address passes untouched. Belongs to the image loader's client only.
 */
class TmdbPictureFallback(private val now: () -> Long = System::currentTimeMillis) : Interceptor {
    @Volatile
    private var serverUntil = 0L

    override fun intercept(chain: Interceptor.Chain): Response {
        val straight = chain.request()
        val other = serverPicture(straight.url) ?: return chain.proceed(straight)
        // Nothing of the viewer's goes to the server: the address of the picture and no headers of the request.
        val server = Request.Builder().url(other).build()
        val serverFirst = now() < serverUntil
        val ways = if (serverFirst) listOf(server, straight) else listOf(straight, server)
        var failure: IOException? = null
        for (way in ways) {
            val answer = try {
                chain.withConnectTimeout(CONNECT_S, TimeUnit.SECONDS).proceed(way)
            } catch (e: IOException) {
                if (chain.call().isCanceled()) throw e
                failure = e
                null
            } ?: continue
            if (isPicture(answer)) {
                serverUntil = if (way !== server) 0L else if (serverFirst) serverUntil else now() + KEEP_MS
                closedNow.value = false
                return answer
            }
            answer.close()
            failure = IOException("TMDB picture: HTTP ${answer.code}")
        }
        throw failure ?: IOException("TMDB picture: no answer")
    }

    /** A closed country is answered with a page or a 403; the server without the pictures answers with a page too. */
    private fun isPicture(answer: Response): Boolean =
        answer.isSuccessful && answer.body?.contentType()?.type != "text"

    companion object {
        private const val SERVER = "https://nutrokstore.xyz/skmate/tmdb/"
        private const val KEEP_MS = 24 * 3_600_000L
        private const val CONNECT_S = 6
        private const val PATH_PARTS = 4
        private val HOSTS = setOf("image.tmdb.org", "media.themoviedb.org")
        private val FILE = Regex("""[A-Za-z0-9]{8,64}\.(?:jpg|png)""")

        /** The sizes the server keeps; any other ("original", a provider's "w600_and_h900_bestv2") is asked as w500. */
        private val SIZES = setOf("w92", "w154", "w185", "w300", "w342", "w500", "w780", "w1280")

        /** The same picture on SkMate's server, or null for an address that is not a TMDB picture. */
        internal fun serverPicture(url: HttpUrl): HttpUrl? {
            val parts = url.pathSegments
            if (url.host !in HOSTS || parts.size != PATH_PARTS || parts[0] != "t" || parts[1] != "p") return null
            val (size, file) = parts.takeLast(2)
            if (!FILE.matches(file)) return null
            return "$SERVER${if (size in SIZES) size else "w500"}/$file".toHttpUrl()
        }

        private val closedNow = MutableStateFlow(false)

        /** Neither TMDB nor the server gave a picture when last looked: Settings › Film posters says so. */
        val closed: StateFlow<Boolean> = closedNow.asStateFlow()

        /** Told by the settings screen, which looks when it opens. */
        fun setClosed(value: Boolean) { closedNow.value = value }

        /** A film everyone knows: whether its poster comes tells whether any does. */
        const val SAMPLE = "${TmdbProvider.IMAGE_BASE}/w92/y6QnREbCTPmI4TvkqIsfydDjrns.jpg"
    }
}
