package tv.own.owntv.core.repository

import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.CRC32
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.Headers
import tv.own.owntv.core.epg.SeenFile
import tv.own.owntv.core.network.HttpClient

/** How a guide file is recognised next time: the server's marks and a sum of its bytes. */
internal class FeedMarks {
    var etag = ""
        private set
    var lastModified = ""
        private set

    /** Null until the file was read to its last byte. */
    var sum: String? = null

    fun read(headers: Headers) {
        etag = headers["ETag"].orEmpty()
        lastModified = headers["Last-Modified"].orEmpty()
    }
}

/** What a download for an automatic refresh, of a guide or a playlist, brought. */
internal sealed interface FetchedGuide {
    val marks: FeedMarks

    /** The file already read, by the server's word or by its sum. */
    class Same(override val marks: FeedMarks) : FetchedGuide

    /** Another file, or half of one if the connection [broke]. */
    class Fresh(override val marks: FeedMarks, val broke: IOException?) : FetchedGuide
}

/**
 * Downloads a guide to a file before anything reads it. The file is compared with the one read last time first, and
 * the connection is over by the time the reading pauses for the viewer.
 */
internal class GuideFetch(private val http: HttpClient) {
    /** [seen] when what is stored still answers for that very file. */
    suspend fun download(
        url: String,
        userAgent: String?,
        attempts: Int,
        seen: SeenFile?,
        to: File,
        headers: Map<String, String> = emptyMap(),
    ): FetchedGuide {
        val marks = FeedMarks()
        var received = 0L
        try {
            GzipCacheStream(to.outputStream()).use { out ->
                http.get(url, userAgent, maxAttempts = attempts, headers = headers + conditions(seen), onHeaders = marks::read) { input ->
                    val summed = SummedStream(input)
                    val buffer = ByteArray(BUFFER)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = summed.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        received += n
                    }
                    marks.sum = summed.sum()
                }
            }
        } catch (c: CancellationException) {
            to.delete()
            throw c
        } catch (e: IOException) {
            if (seen != null && (e as? HttpClient.HttpStatusException)?.code == NOT_MODIFIED) {
                to.delete()
                return FetchedGuide.Same(marks)
            }
            if (received == 0L) {
                to.delete()
                throw e
            }
            return FetchedGuide.Fresh(marks, e)
        }
        return if (seen != null && marks.sum == seen.sum) FetchedGuide.Same(marks) else FetchedGuide.Fresh(marks, null)
    }

    private fun conditions(seen: SeenFile?): Map<String, String> =
        if (seen == null) emptyMap() else mapOf("If-None-Match" to seen.etag, "If-Modified-Since" to seen.lastModified)

    private companion object {
        const val NOT_MODIFIED = 304
        const val BUFFER = 64 * 1024
    }
}

/** Sums up the bytes read through it. */
internal class SummedStream(input: InputStream) : FilterInputStream(input) {
    private val crc = CRC32()
    private var size = 0L

    override fun read(): Int = super.read().also {
        if (it >= 0) {
            crc.update(it)
            size++
        }
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also {
        if (it > 0) {
            crc.update(b, off, it)
            size += it
        }
    }

    fun sum(): String = "$size-${crc.value}"
}

/** Reads what the parser left unread, so the sum covers the whole file. */
internal fun InputStream.drain() {
    val rest = ByteArray(8 * 1024)
    while (read(rest) >= 0) Unit
}
