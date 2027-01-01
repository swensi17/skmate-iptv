package tv.own.owntv.core.update

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import org.json.JSONArray
import org.json.JSONObject

/**
 * One published version this device can install. [sha256] is GitHub's own sum of its file, null if it has none.
 * [fromPage]: read off GitHub's pages, which name neither the size nor the sum; the file is taken only once
 * [ReleasePages.file] has given its sum.
 */
data class AppRelease(
    val version: String,
    val publishedAtMs: Long,
    val apkUrl: String,
    val bytes: Long,
    val sha256: String?,
    val fromPage: Boolean = false,
)

/** Where a release stands against the version that is running. */
enum class ReleaseAge { OLDER, INSTALLED, NEWER }

/** The releases page of the project as a list to choose a version from: what can be installed here, newest first. */
object ReleaseList {
    private const val MOST_PAGES = 20
    internal val VERSION = Regex("""^v?(\d+(?:\.\d+){1,3})$""")
    private val SHA256 = Regex("""^sha256:([0-9a-f]{64})$""")

    /**
     * [json] is GitHub's answer for the releases of [repo]. Drafts, trial builds, releases without a file for [abi] and
     * files that are not this project's own are left out, so nothing in the list leads anywhere else.
     */
    fun parse(json: String, repo: String, abi: ReleaseAbi): List<AppRelease> {
        val all = JSONArray(json)
        return (0 until all.length())
            .mapNotNull { all.optJSONObject(it) }
            .filterNot { it.optBoolean("draft") || it.optBoolean("prerelease") }
            .mapNotNull { release(it, "https://github.com/$repo/releases/download/", abi) }
            .distinctBy { it.version }
            .sortedWith { a, b -> compare(b.version, a.version) }
    }

    /**
     * GitHub gives at most [size] releases to a page: [first] and, while a page is full, the ones after it from [next],
     * as one list. Without them the oldest versions fell out of the list as new ones came.
     */
    fun everyPage(first: String, size: Int, next: (Int) -> String): String {
        val all = JSONArray(first)
        var got = all.length()
        var page = 1
        while (got == size && page < MOST_PAGES) {
            page++
            val more = JSONArray(next(page))
            got = more.length()
            for (i in 0 until got) all.put(more.get(i))
        }
        return all.toString()
    }

    /** [known] with the versions only [more] has, newest first. */
    fun joined(known: List<AppRelease>, more: List<AppRelease>): List<AppRelease> =
        (known + more).distinctBy { it.version }.sortedWith { a, b -> compare(b.version, a.version) }

    private fun release(o: JSONObject, home: String, abi: ReleaseAbi): AppRelease? {
        val version = VERSION.find(o.optString("tag_name"))?.groupValues?.get(1)
        val files = o.optJSONArray("assets") ?: JSONArray()
        val byUrl = (0 until files.length())
            .mapNotNull { files.optJSONObject(it) }
            .associateBy { it.optString("browser_download_url") }
            .filterKeys { it.startsWith(home) }
        val url = pickReleaseApk(byUrl.map { (url, file) -> file.optString("name") to url }, abi)
        val file = byUrl[url]
        return if (version == null || url == null || file == null) null else AppRelease(
            version = version,
            publishedAtMs = dateOf(o.optString("published_at")),
            apkUrl = url,
            bytes = file.optLong("size"),
            sha256 = sumOf(file),
        )
    }

    /** GitHub's own sum of an asset, null if it gives none. */
    internal fun sumOf(asset: JSONObject): String? = SHA256.find(asset.optString("digest"))?.groupValues?.get(1)

    internal fun dateOf(iso: String): Long = runCatching {
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT)
        format.timeZone = TimeZone.getTimeZone("UTC")
        format.parse(iso)?.time
    }.getOrNull() ?: 0L

    /** By the numbers, so 2.10.0 is after 2.9.19; a missing number counts as zero. */
    fun compare(a: String, b: String): Int {
        val left = numbers(a)
        val right = numbers(b)
        return (0 until maxOf(left.size, right.size))
            .map { (left.getOrElse(it) { 0 }).compareTo(right.getOrElse(it) { 0 }) }
            .firstOrNull { it != 0 } ?: 0
    }

    private fun numbers(version: String): List<Int> =
        version.removePrefix("v").substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }

    fun ageOf(version: String, installed: String): ReleaseAge {
        val order = compare(version, installed)
        return when {
            order < 0 -> ReleaseAge.OLDER
            order == 0 -> ReleaseAge.INSTALLED
            else -> ReleaseAge.NEWER
        }
    }
}
