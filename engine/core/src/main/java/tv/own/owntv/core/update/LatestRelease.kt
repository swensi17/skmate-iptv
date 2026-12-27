package tv.own.owntv.core.update

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import tv.own.owntv.core.brand.BrandName
import java.io.IOException
import java.net.HttpURLConnection

internal class CheckHttpException(val code: Int) : IOException("check: $code")
internal class NoCompatibleApkException : IOException()
internal class InvalidReleaseResponseException : IOException()

/** The newest release: from GitHub's API, and from its pages when the API gives this address no answer. */
internal class LatestRelease(
    private val client: OkHttpClient,
    private val repo: String,
    private val abi: () -> ReleaseAbi = { ReleaseAbi.current() },
) {
    /**
     * Null: nothing has been published yet. A version not above [installed] may come without its file. When the pages
     * do not help either, or give no sum of the file, what stopped the API is thrown.
     */
    fun find(installed: String): UpdateManager.UpdateInfo? = try {
        at("https://api.github.com/repos/$repo/releases/latest")
    } catch (e: NoCompatibleApkException) {
        throw e // the API did answer
    } catch (e: IOException) {
        fromPages(installed) ?: throw e
    }

    /** The release described at [url], as the API describes one. */
    fun at(url: String): UpdateManager.UpdateInfo? {
        val request = Request.Builder().url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", BrandName.SHORT)
            .build()
        return client.newCall(request).execute().use { response ->
            when {
                response.code == HttpURLConnection.HTTP_NOT_FOUND -> null
                !response.isSuccessful -> throw CheckHttpException(response.code)
                else -> read(response.body.string())
            }
        }
    }

    /** Null: nothing for this device, and nothing wrong with that (a release without a file for Android 6). */
    private fun read(body: String): UpdateManager.UpdateInfo? {
        val o = runCatching { JSONObject(body) }.getOrNull()
        val version = o?.optString("tag_name")?.removePrefix("v")?.takeIf { it.isNotBlank() }
        val assets = o?.optJSONArray("assets")
        if (version == null || assets == null) throw InvalidReleaseResponseException()
        val byUrl = (0 until assets.length()).mapNotNull { assets.optJSONObject(it) }
            .filter { it.optString("name").isNotBlank() }
            .associateBy { it.optString("browser_download_url") }.filterKeys { it.isNotBlank() }
        val url = pickReleaseApk(byUrl.map { (url, file) -> file.optString("name") to url }, abi())
            ?: if (abi() == ReleaseAbi.ANDROID6) return null else throw NoCompatibleApkException()
        val notes = o.optString("body").take(MOST_NOTES)
        return UpdateManager.UpdateInfo(version, notes, url, byUrl[url]?.let(ReleaseList::sumOf))
    }

    private fun fromPages(installed: String): UpdateManager.UpdateInfo? = try {
        val pages = ReleasePages(client, repo)
        pages.latest()?.let { version ->
            if (ReleaseList.ageOf(version, installed) != ReleaseAge.NEWER) {
                UpdateManager.UpdateInfo(version, notes = "", apkUrl = "")
            } else {
                val file = pages.file(version, abi())
                when {
                    file != null -> UpdateManager.UpdateInfo(version, notes = "", apkUrl = file.apkUrl, sha256 = file.sha256)
                    abi() == ReleaseAbi.ANDROID6 -> UpdateManager.UpdateInfo(installed, notes = "", apkUrl = "")
                    else -> null
                }
            }
        }
    } catch (_: IOException) {
        null
    }

    private companion object {
        const val MOST_NOTES = 16_000
    }
}
