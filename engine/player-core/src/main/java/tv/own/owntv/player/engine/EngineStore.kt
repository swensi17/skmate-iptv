package tv.own.owntv.player.engine

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * The place an [EnginePack] is kept in, and the way it gets there: fetched to a partial file that a broken download
 * goes on from, unpacked beside its place, summed, made read-only and only then moved in. What is in place is whole.
 * Blocking: for a background thread.
 */
internal class EngineStore(
    private val root: File,
    private val pack: EnginePack,
    private val client: () -> OkHttpClient,
    private val space: (File) -> Long = File::getUsableSpace,
) {
    enum class Outcome { READY, NO_SPACE, FAILED, STOPPED }

    private val home = File(root, pack.id)
    private val part = File(root, "${pack.id}.part")
    private val unpacked = File(root, "${pack.id}.new")

    /** Every library is in its place at its full size. Its sum was checked when it was put there. */
    fun installed(): Boolean = pack.libs.all { file(it).length() == it.bytes }

    fun file(lib: EngineLib): File = File(home, lib.name)

    fun remove() {
        home.deleteRecursively()
        part.delete()
    }

    /** Everything of other versions of this engine, and what an interrupted unpacking left. */
    fun tidy() {
        val own = setOf(home.name, part.name)
        root.listFiles().orEmpty().filter { it.name.startsWith("${pack.name}-") && it.name !in own }.forEach { it.deleteRecursively() }
    }

    /**
     * Fetches and puts in place what is missing, from the first of [addresses] that gives the right file. [pace] is told
     * of every piece as it comes and may hold the download back; false from it stops it, to go on later.
     */
    fun fetch(addresses: List<String>, onPercent: (Int) -> Unit, pace: (Int) -> Boolean): Outcome {
        if (installed()) return Outcome.READY
        root.mkdirs()
        trouble = ""
        for (address in addresses) {
            // The libraries, the archive beside them (about half their size), and some room left for the box itself.
            if (space(root) < pack.bytes + pack.bytes * ARCHIVE_PERCENT / PERCENT - part.length() + SPARE_BYTES) return Outcome.NO_SPACE
            try {
                if (!download(address + pack.fileName, onPercent, pace)) return Outcome.STOPPED
                unpack()
                return Outcome.READY
            } catch (e: DamagedException) {
                // Not the file asked for: nothing of it may be gone on from.
                part.delete()
                note("$address: ${e.message}")
            } catch (e: IOException) {
                note("$address: ${e.javaClass.simpleName} ${e.message}")
                // The room went to something else meanwhile: what has come so far must not keep the app from starting.
                if (space(root) < SPARE_BYTES) { part.delete(); return Outcome.NO_SPACE }
            } finally {
                unpacked.deleteRecursively()
            }
        }
        return Outcome.FAILED
    }

    /** What went wrong the last time, for the diagnostics log. */
    var trouble: String = ""
        private set

    private fun note(what: String) {
        trouble = if (trouble.isEmpty()) what else "$trouble; $what"
    }

    /** False when [pace] stopped it. */
    private fun download(url: String, onPercent: (Int) -> Unit, pace: (Int) -> Boolean): Boolean {
        val have = part.length()
        val request = Request.Builder().url(url).header("Accept-Encoding", "identity")
            .apply { if (have > 0) header("Range", "bytes=$have-") }.build()
        client().newCall(request).execute().use { response ->
            // Everything had come already, and only the unpacking was cut short.
            if (response.code == RANGE_PAST_END && have > 0) return true
            if (!response.isSuccessful) throw IOException("http ${response.code}")
            val from = if (response.code == PARTIAL) have else 0L
            if (from > 0 && startOf(response) != from) throw DamagedException("another part was sent")
            return save(response, from, onPercent, pace)
        }
    }

    private fun save(response: Response, from: Long, onPercent: (Int) -> Unit, pace: (Int) -> Boolean): Boolean {
        val length = response.body.contentLength()
        val total = if (length >= 0) from + length else -1L
        if (total > pack.bytes) throw DamagedException("$total bytes is too much")
        var done = from
        val input = response.body.byteStream() // closed with the response
        FileOutputStream(part, from > 0).use { out ->
            val buffer = ByteArray(BUFFER)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                done += n
                if (done > pack.bytes) throw DamagedException("more than $done bytes")
                if (total > 0) onPercent((done * PERCENT / total).toInt())
                if (!pace(n)) return false
            }
        }
        if (total > 0 && done != total) throw IOException("cut at $done of $total")
        return true
    }

    private fun startOf(response: Response): Long? =
        response.header("Content-Range")?.substringAfter("bytes ")?.substringBefore('-')?.trim()?.toLongOrNull()

    private fun unpack() {
        unpacked.deleteRecursively()
        if (!unpacked.mkdirs()) throw IOException("no folder")
        val wanted = pack.libs.associateBy { it.name }.toMutableMap()
        try {
            ZipInputStream(part.inputStream().buffered(BUFFER)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    // Only the names this build knows: a path in an archive never decides where a file goes.
                    val lib = wanted.remove(entry.name) ?: throw DamagedException("unknown file inside")
                    extract(zip, lib)
                }
            }
        } catch (e: java.util.zip.ZipException) {
            throw DamagedException(e.message ?: "bad archive")
        } catch (e: java.io.EOFException) {
            throw DamagedException(e.message ?: "short archive")
        }
        if (wanted.isNotEmpty()) throw DamagedException("missing ${wanted.keys}")
        home.deleteRecursively()
        if (!unpacked.renameTo(home)) throw IOException("could not be put in place")
        part.delete()
    }

    private fun extract(zip: ZipInputStream, lib: EngineLib) {
        val digest = MessageDigest.getInstance("SHA-256")
        val file = File(unpacked, lib.name)
        var bytes = 0L
        FileOutputStream(file).use { out ->
            val buffer = ByteArray(BUFFER)
            while (true) {
                val n = zip.read(buffer)
                if (n < 0) break
                bytes += n
                if (bytes > lib.bytes) throw DamagedException("${lib.name} is too large")
                out.write(buffer, 0, n)
                digest.update(buffer, 0, n)
            }
            // On the disk before it is moved into place: a box unplugged now must not find a hole there.
            out.fd.sync()
        }
        val sum = digest.digest().joinToString("") { "%02x".format(it) }
        if (bytes != lib.bytes || sum != lib.sha256) throw DamagedException("${lib.name} is not the pinned file")
        // Newer Android loads native code only from files nobody can write to.
        if (!file.setReadOnly()) throw IOException("could not be made read-only")
    }

    private class DamagedException(message: String) : IOException(message)

    private companion object {
        const val BUFFER = 64 * 1024
        const val PERCENT = 100
        const val ARCHIVE_PERCENT = 60
        const val PARTIAL = 206
        const val RANGE_PAST_END = 416
        const val SPARE_BYTES = 100L * 1024 * 1024
    }
}
