package tv.own.owntv.core.metadata

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.IOException
import java.util.concurrent.TimeUnit.MILLISECONDS

/**
 * TMDB's pictures where TMDB's picture server is closed: some DNS servers answer 127.0.0.1 for it, in Russia above all.
 * The same picture is then asked from SkMate's own server, which keeps them on its disk. The straight way goes first,
 * so only those who need the server load it ([TmdbWay]). A closed picture often starts and then stops halfway, so the
 * picture is read whole here: half of one is a failure like any other, and the next way is asked. Some providers close
 * SkMate's server as well: the third way is the copy on skmate.uz ([spare]), which has the studios' [marks] too. Every
 * other address passes untouched. Belongs to the image loader's client only.
 */
class TmdbPictureFallback(
    private val way: TmdbWay = TmdbWay(),
    private val spare: TmdbWay = TmdbWay(keepMs = TmdbWay.SPARE_MS),
    private val marks: TmdbWay = TmdbWay(),
    private val waitMs: Int = WAIT_MS,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val straight = chain.request()
        // Nothing of the viewer's goes to the servers: the address of the picture and no headers of the request.
        val server = serverPicture(straight.url)?.let(::bare)
        val copy = (if (server == null) spareMark(straight.url) else sparePicture(straight.url))?.let(::bare)
            ?: return chain.proceed(straight)
        val copyWay = if (server == null) marks else spare
        val ways = listOfNotNull(straight, server, copy).toMutableList()
        // The one that answered the last time goes first, the others in their own order.
        val first = if (copyWay.serverFirst) copy else server?.takeIf { way.serverFirst }
        if (first != null && ways.remove(first)) ways.add(0, first)
        var failure: IOException? = null
        for (request in ways) {
            val picture = try {
                whole(chain.withConnectTimeout(waitMs, MILLISECONDS).withReadTimeout(waitMs, MILLISECONDS).proceed(request))
            } catch (e: IOException) {
                if (chain.call().isCanceled()) throw e
                failure = e
                null
            } ?: continue
            copyWay.came(server = request === copy)
            if (server != null) {
                way.came(server = request === server)
                closedNow.value = false
            }
            return picture
        }
        throw failure ?: IOException("TMDB picture: no answer")
    }

    private fun bare(url: HttpUrl) = Request.Builder().url(url).build()

    /** The answer with its picture read to the end. */
    private fun whole(answer: Response): Response = answer.use {
        if (!isPicture(it)) throw IOException("TMDB picture: HTTP ${it.code}")
        it.newBuilder().body(it.body.bytes().toResponseBody(it.body.contentType())).build()
    }

    /** A closed country is answered with a page or a 403; the server without the pictures answers with a page too. */
    private fun isPicture(answer: Response): Boolean =
        answer.isSuccessful && answer.body.contentType()?.type != "text"

    companion object {
        /** A closed address may take the connection and stay silent: so long is waited before the next way. */
        private const val WAIT_MS = 4_000
        private const val PATH_PARTS = 4
        private val HOSTS = setOf("image.tmdb.org", "media.themoviedb.org")
        private val FILE = Regex("""[A-Za-z0-9]{8,64}\.(?:jpg|png)""")

        /** The sizes the server keeps; any other ("original", a provider's "w600_and_h900_bestv2") is asked as w500. */
        private val SIZES = setOf("w92", "w154", "w185", "w300", "w342", "w500", "w780", "w1280")

        /** The same picture on SkMate's server, or null for an address that is not a TMDB picture. */
        internal fun serverPicture(url: HttpUrl): HttpUrl? {
            val (size, file) = pictureOf(url) ?: return null
            return "${TmdbWay.SERVER}${if (size in SIZES) size else "w500"}/$file".toHttpUrl()
        }

        /** The same picture on skmate.uz, where there is one size of it. */
        internal fun sparePicture(url: HttpUrl): HttpUrl? =
            pictureOf(url)?.let { (_, file) -> "${TmdbWay.SPARE}p/w342/$file".toHttpUrl() }

        /** A studio's mark of SkMate's server on skmate.uz, or null for any other address. */
        internal fun spareMark(url: HttpUrl): HttpUrl? {
            val file = url.pathSegments.last()
            val isMark = url.host == MARKS_HOST && url.encodedPath == "$MARKS_PATH$file" && file.startsWith("kn-")
            return if (isMark) "${TmdbWay.SPARE}logo/$file".toHttpUrl() else null
        }

        private const val MARKS_HOST = "nutrokstore.xyz"
        private const val MARKS_PATH = "/skmate/tv/logo/"

        /** The size and the file of a TMDB picture; null: it is none. */
        private fun pictureOf(url: HttpUrl): Pair<String, String>? {
            val parts = url.pathSegments
            if (url.host !in HOSTS || parts.size != PATH_PARTS || parts[0] != "t" || parts[1] != "p") return null
            val (size, file) = parts.takeLast(2)
            return if (FILE.matches(file)) size to file else null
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
