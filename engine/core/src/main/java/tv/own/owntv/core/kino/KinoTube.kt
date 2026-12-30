package tv.own.owntv.core.kino

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A channel of YouTube: the newest [clips] of its [count] come with the catalogue, the rest by [KinoTubePages]. */
class KinoTube(val id: String, val name: String, val count: Int, val clips: List<KinoItem>) {
    val hasMore: Boolean get() = count > clips.size
}

/**
 * The clips of channels read so far, kept while the app runs: Back to a channel shows them at once. [ask] reads a page
 * of the server by name.
 */
class KinoTubePages(private val ask: suspend (String) -> String) {
    /** The first [pages] pages of a channel that had [of] clips then. */
    class Had(val of: Int, val clips: List<KinoItem>, val pages: Int, val isWhole: Boolean)

    private val lock = Mutex()
    private val _had = MutableStateFlow<Map<String, Had>>(emptyMap())
    val had: StateFlow<Map<String, Had>> = _had.asStateFlow()

    /** Reads the next page of [tube]; one that did not come is asked for again the next time. */
    suspend fun more(tube: KinoTube) = lock.withLock {
        val now = _had.value.of(tube)
        if (now?.isWhole == true) return@withLock
        val page = now?.pages ?: 0
        val came = KinoReader.clipsOf(ask("tube-${tube.id}-$page.json"))
        val clips = (now?.clips.orEmpty() + came).distinctBy { it.key }
        val isWhole = came.isEmpty() || clips.size >= tube.count
        _had.update { it + (tube.id to Had(tube.count, clips, page + 1, isWhole)) }
    }
}

/** What was read of [tube]; nothing once the channel has another number of clips. */
fun Map<String, KinoTubePages.Had>.of(tube: KinoTube): KinoTubePages.Had? = this[tube.id]?.takeIf { it.of == tube.count }

/** The clips of [tube] that are here: the pages begin with the newest ones again. */
fun Map<String, KinoTubePages.Had>.clipsOf(tube: KinoTube): List<KinoItem> =
    of(tube)?.clips?.ifEmpty { null } ?: tube.clips
