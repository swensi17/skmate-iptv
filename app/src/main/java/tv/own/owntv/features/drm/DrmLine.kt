package tv.own.owntv.features.drm

import android.content.Context
import android.util.Log
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.koin.core.context.GlobalContext
import tv.own.owntv.BuildConfig

private const val WAIT_S = 60L

/** The site is asked well after the design has come up. */
private const val LOOK_AFTER_MS = 60_000L
private const val LOOK_AGAIN_MS = 60 * 60_000L

/** The design's page renewed from the site, without a new app. */
internal class DrmLine(context: Context) {
    private val store = DrmStore(File(context.noBackupFilesDir, "lite"))

    /** The page to open; null for the app's own. [cut]: the last start died before its page was up. */
    fun choose(cut: Boolean): DrmKept? {
        val r = store.choose() ?: return null
        if (cut) store.reject(r)
        Log.i("DrmDesign", if (cut) "page ${r.page} of the site is given up: cut off" else "page ${r.page} of the site")
        return if (cut) null else DrmKept(r, store)
    }

    /** Keeps an eye on the site for as long as the design is open. */
    suspend fun follow() {
        delay(LOOK_AFTER_MS)
        while (true) {
            look()
            delay(LOOK_AGAIN_MS)
        }
    }

    /** Asks the site when a day has passed; without an answer everything stays as it is. */
    private suspend fun look() = withContext(Dispatchers.IO) {
        try {
            val site = DrmSiteFiles(GlobalContext.get().get(), BuildConfig.LITE_SITE)
            val page = DrmUpdate(store, BuildConfig.LITE_KEY, site::get).look(System.currentTimeMillis())
            if (page != null) Log.i("DrmDesign", "page $page of the site is kept for the next opening")
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Log.i("DrmDesign", "no answer from the site: $e")
        } catch (e: IllegalStateException) {
            Log.w("DrmDesign", "the page of the site could not be kept", e)
        }
    }
}

/** Plain requests for files under [base]; nothing is said about the viewer or the TV. */
internal class DrmSiteFiles(client: OkHttpClient, private val base: String) {
    private val http = client.newBuilder().callTimeout(WAIT_S, TimeUnit.SECONDS).build()

    /** Null when the site has no such file or it is longer than [max]. */
    @Throws(IOException::class)
    fun get(name: String, max: Int): ByteArray? =
        http.newCall(Request.Builder().url(base + name).build()).execute().use { answer ->
            val from = answer.body.source()
            if (!answer.isSuccessful || from.request(max + 1L)) null else from.readByteArray()
        }
}
