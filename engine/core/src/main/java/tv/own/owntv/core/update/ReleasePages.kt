package tv.own.owntv.core.update

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import tv.own.owntv.core.brand.BrandName
import java.io.IOException

/**
 * The releases as GitHub's ordinary pages tell them. Its API lets one address ask 60 times an hour, and behind one
 * address of a provider there are many homes; the pages have no such limit. They say less, so a file found here is only
 * ever taken together with its line of the release's own SHA256SUMS.txt.
 */
internal class ReleasePages(client: OkHttpClient, repo: String) {
    private val home = "https://github.com/$repo/releases"
    private val follows = client
    private val stays = client.newBuilder().followRedirects(false).build()

    /** The newest version: the page of the latest release leads to its tag. Null when it leads anywhere else. */
    fun latest(): String? = stays.newCall(request("$home/latest").head().build()).execute().use { response ->
        val place = response.header("Location").orEmpty()
        if (place.startsWith("$home/tag/")) versionOf(place.removePrefix("$home/tag/")) else null
    }

    /** The file of [version] for [abi] with its published sum, or null where the release has no sum for it. */
    fun file(version: String, abi: ReleaseAbi): AppRelease? {
        val sums = text("$home/download/v$version/$SUMS").orEmpty()
        val published = SUM_LINE.findAll(sums).associate { it.groupValues[2] to it.groupValues[1] }
        val ours = ReleaseAbi.entries.map { nameOf(version, it) }.filter { it in published }
        return pickReleaseApk(ours.map { it to it }, abi)?.let { name ->
            val url = "$home/download/v$version/$name"
            AppRelease(version, publishedAtMs = 0L, apkUrl = url, bytes = 0L, sha256 = published[name])
        }
    }

    /** The size of the file at [url], zero when it is not told. */
    fun sizeOf(url: String): Long = follows.newCall(request(url).head().build()).execute().use { response ->
        response.takeIf { it.isSuccessful }?.header("Content-Length")?.toLongOrNull() ?: 0L
    }

    /** The newest releases, ten to a page, up to [pages] of them; the sum and the size are asked when one is taken. */
    fun list(abi: ReleaseAbi, pages: Int): List<AppRelease> {
        // The feed does not say which releases have a file for Android 6, and most have none.
        if (abi == ReleaseAbi.ANDROID6) return emptyList()
        val found = mutableListOf<AppRelease>()
        var next = "$home.atom"
        repeat(pages) {
            val feed = try {
                text(next)
            } catch (e: IOException) {
                // A later page that does not come leaves the versions read so far.
                if (found.isEmpty()) throw e else return found
            }
            val some = ENTRY.findAll(feed.orEmpty()).mapNotNull { entry ->
                val (tag, day) = entry.destructured
                versionOf(tag)?.let { version ->
                    val url = "$home/download/v$version/${nameOf(version, abi)}"
                    AppRelease(version, ReleaseList.dateOf(day), url, bytes = 0L, sha256 = null, fromPage = true)
                }
            }.filter { new -> found.none { it.version == new.version } }.toList()
            if (some.isEmpty()) return found
            found += some
            next = "$home.atom?after=v${some.last().version}"
        }
        return found
    }

    private fun nameOf(version: String, abi: ReleaseAbi): String =
        "${BrandName.NAME.replace(' ', '-')}-v$version-${abi.ending}.apk"

    /** The page's text; null where there is no such page. */
    private fun text(url: String): String? = follows.newCall(request(url).build()).execute().use { response ->
        if (response.code == NOT_FOUND) null else textOf(response)
    }

    private fun textOf(response: Response): String {
        if (!response.isSuccessful) throw IOException("releases: ${response.code}")
        return response.peekBody(MOST_BYTES).string()
    }

    private fun request(url: String) = Request.Builder().url(url).header("User-Agent", BrandName.SHORT)

    private fun versionOf(tag: String): String? = ReleaseList.VERSION.find(tag)?.groupValues?.get(1)

    private companion object {
        const val SUMS = "SHA256SUMS.txt"
        const val NOT_FOUND = 404
        const val MOST_BYTES = 2L * 1024 * 1024
        val SUM_LINE = Regex("""^([0-9a-f]{64}) [ *](\S+)\r?$""", RegexOption.MULTILINE)
        val ENTRY = Regex(
            """<entry>\s*<id>tag:github\.com,2008:Repository/\d+/([^<]+)</id>\s*<updated>([^<]+)</updated>""",
        )
    }
}
