package tv.own.owntv.core.kino

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.SystemClock
import android.util.Log
import androidx.core.content.edit
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException
import tv.own.owntv.core.network.HttpClient

/**
 * The catalogue of the film hall and the list of well-known films, from SkMate's servers ([KinoWays]). Both are kept in files:
 * without the network the kept ones serve, of whatever age. The author changes the catalogue at any time ([news]); the
 * well-known films are asked for once a day.
 */
@Suppress("TooManyFunctions")
class KinoStore(context: Context, private val http: HttpClient) {
    private class Known(val at: Long, val titles: KnownTitles)

    private val knownFile = File(context.filesDir, "kino_$KNOWN")
    private val isDebug = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs by lazy { context.getSharedPreferences("kino_way", Context.MODE_PRIVATE) }
    private val ways = KinoWays(
        get = { http.getText(it) },
        saved = { prefs.getInt(WAY, KinoWays.MAIN) },
        save = { way -> prefs.edit { putInt(WAY, way) } },
    )

    /** Whether YouTube opens here. */
    val gate = TubeGate(
        probe = {
            val headers = mapOf("Cache-Control" to "no-cache")
            // A provider may answer with a page of its own.
            http.get(PROBE, HttpClient.FALLBACK_USER_AGENT, headers = headers) { it.read() }.let { it != -1 && it != '<'.code }
        },
        reaches = { ways.text("version").isNotEmpty() },
        saved = { prefs.getBoolean(CLOSED, false) },
        save = { isClosed -> prefs.edit { putBoolean(CLOSED, isClosed) } },
        scope = scope,
    )
    /** What was watched, for the ten most watched; the app being written tells nothing. */
    val watches = KinoWatches(
        send = { key -> if (!isDebug) http.get(WATCHED + key) { } },
        saved = { prefs.getString(TOLD, null).orEmpty() },
        save = { told -> prefs.edit { putString(TOLD, told) } },
        today = { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) },
        now = SystemClock::elapsedRealtime,
        scope = scope,
    )
    private val came = MutableStateFlow<KinoHall?>(null)
    private val keep = KinoKeep(File(context.filesDir, "kino_hall"), ways::last, ways::text)
    private val tubes = KinoTubePages(ways::text)
    private val queue = ClipQueue(tubes)
    private val facts = ConcurrentHashMap<String, ClipFacts>()
    private val knownLock = Mutex()
    private var known: Known? = null

    /** The catalogue, null till it comes. Where YouTube is closed it has only what plays without it. */
    val hall: Flow<KinoHall?> = combine(came, gate.isClosed) { hall, isClosed -> if (isClosed) hall?.whereClosed() else hall }
        .flowOn(Dispatchers.Default)

    /** Brings the [hall], the kept one if there is one; false when it never came and does not come now. */
    suspend fun load(): Boolean = asked("hall") { keep.hall() }?.also { came.value = it } != null

    /** Asks whether the [hall] is another one now. */
    suspend fun look() {
        scope.launch { gate.look() }
        asked("news") { keep.news() }?.let { came.value = it }
    }

    /** The pages read of the channels. */
    val clips: StateFlow<Map<String, KinoTubePages.Had>> get() = tubes.had

    /** Reads the next page of a channel into [clips]; false when it did not come. */
    suspend fun moreOf(tube: KinoTube): Boolean = asked("tube") { tubes.more(tube); true } ?: false

    /** Reads a channel whole into [clips]; false when it did not come. */
    suspend fun allOf(tube: KinoTube): Boolean = asked("tube") { tubes.all(tube); true } ?: false

    /** What the site of [item] says of it; null: no such, or it did not come, and the next page asks again. */
    suspend fun about(item: KinoItem): ClipFacts? {
        val key = item.siteKey ?: return null
        return facts[key] ?: asked("about") { ClipFacts.of(ways.text("about-$key.json")) }
            ?.also { facts[key] = it }
    }

    /** What plays before and after [item] among the clips of [all] categories. */
    suspend fun sides(item: KinoItem, all: List<KinoTube>): ClipSides = withContext(Dispatchers.Default) {
        queue.around(item, all, { allOf(it) }) { about(item)?.channel }
    }

    /** What viewers marked in the video of that [name] ([SkipNames]); null: nothing, or it did not come. */
    suspend fun skips(name: String): SkipMarks? =
        asked("skip") { SkipMarks.of(ways.text("skip-$name.json")) }

    /** Without it a viewer's films keep the names and pictures of their own playlist. */
    suspend fun known(): KnownTitles = knownLock.withLock {
        val now = System.currentTimeMillis()
        val old = known ?: withContext(Dispatchers.IO) { keptKnown() }
        val fresh = old?.takeIf { now - it.at in 0 until DAY_MS } ?: asked(KNOWN) { loadKnown(now) } ?: old
        known = fresh
        fresh?.titles ?: KnownTitles.None
    }

    private fun keptKnown(): Known? = runCatching {
        if (knownFile.exists()) Known(knownFile.lastModified(), KinoReader.knownOf(knownFile.readText())) else null
    }.getOrNull()

    private suspend fun loadKnown(now: Long): Known {
        val text = ways.text(KNOWN)
        val made = Known(now, KinoReader.knownOf(text))
        runCatching {
            val part = File(knownFile.path + ".part")
            part.writeText(text)
            part.renameTo(knownFile)
        }
        return made
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun <T> asked(what: String, read: suspend () -> T): T? = withContext(Dispatchers.IO) {
        try {
            read()
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Log.w(TAG, "$what: ${e.message}")
            null
        } catch (e: JSONException) {
            Log.w(TAG, "$what is not read: ${e.message}")
            null
        } catch (e: RuntimeException) {
            Log.w(TAG, "$what failed", e)
            null
        }
    }

    private companion object {
        const val TAG = "KinoStore"
        const val WAY = "way"
        const val CLOSED = "tube_closed"
        const val TOLD = "told"
        const val WATCHED = "https://nutrokstore.xyz/skmate/tv/kino/w/"
        const val PROBE = "https://www.youtube.com/favicon.ico"
        const val KNOWN = "known.json"
        const val DAY_MS = 86_400_000L
    }
}
