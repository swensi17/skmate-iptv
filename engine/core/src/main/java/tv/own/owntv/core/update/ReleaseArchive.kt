package tv.own.owntv.core.update

import android.content.Context
import android.util.Log
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import tv.own.owntv.core.CoreBuildInfo
import tv.own.owntv.core.brand.BrandName

/**
 * Every published version of the app, to go back to one of them. The list comes from the project's releases on GitHub,
 * where an address may ask only so many times an hour: it is kept on disk, shown again without asking for a few
 * minutes and then only asked whether it has changed. Requests carry the app's name and nothing about the viewer.
 */
class ReleaseArchive(private val context: Context, private val client: OkHttpClient) {

    enum class Problem { SPACE, NETWORK, DAMAGED, STORAGE }

    /** [needed]: the room the file takes, where that is the [problem]. */
    class SaveException(val problem: Problem, cause: Throwable? = null, val needed: Long = 0L) : IOException(problem.name, cause)

    val installed: String = CoreBuildInfo.versionName

    private val pages by lazy { ReleasePages(client, CoreBuildInfo.releaseRepo) }

    /** The page of [release] on GitHub, to get the file from on another device. */
    fun pageOf(release: AppRelease): String = "github.com/${CoreBuildInfo.releaseRepo}/releases/tag/v${release.version}"

    /** The versions this device can install, newest first. Without a connection the last list seen, if there is one. */
    suspend fun list(): Result<List<AppRelease>> = withContext(Dispatchers.IO) {
        val kept = File(context.cacheDir, LIST_FILE)
        runCatching {
            val fresh = kept.isFile && System.currentTimeMillis() - kept.lastModified() in 0 until FRESH_MS
            val refused = if (fresh) null else runCatching { refresh(kept) }.exceptionOrNull()
            val known = if (!kept.isFile) emptyList() else ReleaseList.parse(kept.readText(), CoreBuildInfo.releaseRepo, ReleaseAbi.current())
            if (refused == null) known else withPages(known).ifEmpty { throw refused }
        }
    }

    /** The API gives this address no answer: what is new since the list was kept, or all of it, is read off the pages. */
    private fun withPages(known: List<AppRelease>): List<AppRelease> {
        val pages = runCatching { pages.list(ReleaseAbi.current(), if (known.isEmpty()) ALL_PAGES else 1) }.getOrDefault(emptyList())
        return ReleaseList.joined(known, pages)
    }

    private fun refresh(kept: File) {
        val tag = File(context.cacheDir, TAG_FILE)
        val known = if (kept.isFile && tag.isFile) tag.readText() else null
        ask(page = 1, known).use { response ->
            if (response.code == NOT_MODIFIED) {
                kept.setLastModified(System.currentTimeMillis())
                return
            }
            if (!response.isSuccessful) throw IOException("releases: ${response.code}")
            val all = ReleaseList.everyPage(response.body.string(), PAGE) { page ->
                ask(page, known = null).use { more ->
                    if (!more.isSuccessful) throw IOException("releases: ${more.code}")
                    more.body.string()
                }
            }
            // Read once before it is kept: an answer that is not a list must not replace a good one.
            ReleaseList.parse(all, CoreBuildInfo.releaseRepo, ReleaseAbi.current())
            kept.writeText(all)
            tag.writeText(response.header("ETag").orEmpty())
        }
    }

    private fun ask(page: Int, known: String?): Response {
        val request = Request.Builder()
            .url("https://api.github.com/repos/${CoreBuildInfo.releaseRepo}/releases?per_page=$PAGE&page=$page")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", BrandName.SHORT)
            .apply { if (known != null) header("If-None-Match", known) }
            .build()
        return client.newCall(request).execute()
    }

    /**
     * Downloads [chosen], checks it against GitHub's own sum and that it is this very app, and puts it in the TV's
     * Download folder. Returns the name of the file there; fails with a [SaveException].
     */
    suspend fun save(chosen: AppRelease, onProgress: (Int) -> Unit): Result<String> = withContext(Dispatchers.IO) {
        val part = File(context.cacheDir, "release-${chosen.version}.part")
        val saved = runCatching {
            val release = if (chosen.fromPage) withFile(chosen) else chosen
            val needed = release.bytes * COPIES
            if (context.cacheDir.usableSpace < needed) throw SaveException(Problem.SPACE, needed = needed)
            download(release, part, onProgress)
            if (!isThisApp(part)) throw SaveException(Problem.DAMAGED)
            store(part, release)
        }
        part.delete()
        currentCoroutineContext().ensureActive()
        saved.onFailure { Log.w(TAG, "version ${chosen.version} not saved: ${it.message}", it.cause ?: it) }
        saved
    }

    /** The file of a version read off the pages. Without its published sum it is not taken. */
    private fun withFile(chosen: AppRelease): AppRelease = try {
        val file = pages.file(chosen.version, ReleaseAbi.current()) ?: throw IOException("no published sum for ${chosen.version}")
        file.copy(bytes = pages.sizeOf(file.apkUrl))
    } catch (e: IOException) {
        throw SaveException(Problem.NETWORK, e)
    }

    private suspend fun download(release: AppRelease, part: File, onProgress: (Int) -> Unit) {
        val request = Request.Builder().url(release.apkUrl).header("User-Agent", BrandName.SHORT).build()
        val sum = try {
            client.newCall(request).execute().use { response ->
                copy(response, part, release.bytes, onProgress)
            }
        } catch (e: IOException) {
            throw SaveException(Problem.NETWORK, e)
        }
        val short = release.bytes > 0 && part.length() != release.bytes
        val other = release.sha256 != null && release.sha256 != sum
        if (short || other) throw SaveException(if (short) Problem.NETWORK else Problem.DAMAGED)
    }

    /** Writes the answer to [part] and returns its SHA-256. */
    private suspend fun copy(response: Response, part: File, bytes: Long, onProgress: (Int) -> Unit): String {
        if (!response.isSuccessful) throw IOException("download: ${response.code}")
        val digest = MessageDigest.getInstance("SHA-256")
        val job = currentCoroutineContext()
        val input = response.body.byteStream() // closed with the response
        var done = 0L
        part.outputStream().use { out ->
            val buffer = ByteArray(BUFFER)
            var n = input.read(buffer)
            while (n >= 0) {
                job.ensureActive()
                out.write(buffer, 0, n)
                digest.update(buffer, 0, n)
                done += n
                if (bytes > 0) onProgress((done * PERCENT / bytes).toInt().coerceAtMost(PERCENT))
                n = input.read(buffer)
            }
        }
        return digest.digest().joinToString("") { (it.toInt() and BYTE).toString(HEX).padStart(2, '0') }
    }

    private fun isThisApp(apk: File): Boolean =
        context.packageManager.getPackageArchiveInfo(apk.absolutePath, 0)?.packageName == context.packageName

    private fun store(part: File, release: AppRelease): String = try {
        val name = "${BrandName.NAME.replace(' ', '-')}-v${release.version}.apk"
        PublicDownloads.save(context, part, name, APK_MIME)
    } catch (e: IOException) {
        throw SaveException(Problem.STORAGE, e)
    }

    private companion object {
        const val TAG = "ReleaseArchive"
        const val LIST_FILE = "releases.json"
        const val TAG_FILE = "releases.etag"
        const val APK_MIME = "application/vnd.android.package-archive"
        const val PAGE = 100

        /** Of ten releases each; the list ends by itself at an empty one. */
        const val ALL_PAGES = 50
        const val FRESH_MS = 10L * 60 * 1000
        const val NOT_MODIFIED = 304

        /** The download and its copy in the Download folder lie on the same storage for a moment. */
        const val COPIES = 2
        const val BUFFER = 64 * 1024
        const val PERCENT = 100
        const val BYTE = 0xFF
        const val HEX = 16
    }
}
