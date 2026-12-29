package tv.own.owntv.core.kino

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException
import tv.own.owntv.core.network.HttpClient
import java.io.File
import java.io.IOException

/**
 * The catalogue of the film hall and the list of well-known films, from SkMate's server. Each is asked once a day and
 * kept in a file: without the network the kept one serves, of whatever age.
 */
class KinoStore(context: Context, private val http: HttpClient) {
    private class Kept<T>(val at: Long, val value: T)

    private val folder = context.filesDir
    private val hallLock = Mutex()
    private val knownLock = Mutex()
    private var hall: Kept<KinoHall>? = null
    private var known: Kept<KnownTitles>? = null

    /** Null when it never came and does not come now. */
    suspend fun hall(): KinoHall? = hallLock.withLock {
        fresh("v1.json", hall, KinoReader::hallOf)?.also { hall = it }?.value
    }

    /** Without it a viewer's films keep the names and pictures of their own playlist. */
    suspend fun known(): KnownTitles = knownLock.withLock {
        fresh("known.json", known, KinoReader::knownOf)?.also { known = it }?.value ?: KnownTitles.None
    }

    private suspend fun <T> fresh(name: String, had: Kept<T>?, read: (String) -> T): Kept<T>? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val file = File(folder, "kino_$name")
        val old = had ?: kept(file, read)
        if (old != null && now - old.at in 0 until DAY_MS) return@withContext old
        try {
            val text = http.getText(SERVER + name)
            val made = Kept(now, read(text))
            runCatching {
                val part = File(folder, "kino_$name.part")
                part.writeText(text)
                part.renameTo(file)
            }
            made
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Log.w(TAG, "$name: ${e.message}")
            old
        } catch (e: JSONException) {
            Log.w(TAG, "$name is not read: ${e.message}")
            old
        }
    }

    private fun <T> kept(file: File, read: (String) -> T): Kept<T>? =
        runCatching { if (file.exists()) Kept(file.lastModified(), read(file.readText())) else null }.getOrNull()

    private companion object {
        const val TAG = "KinoStore"
        const val SERVER = "https://nutrokstore.xyz/skmate/tv/kino/"
        const val DAY_MS = 86_400_000L
    }
}
