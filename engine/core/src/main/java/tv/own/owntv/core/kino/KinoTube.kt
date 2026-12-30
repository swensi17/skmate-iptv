package tv.own.owntv.core.kino

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * A channel of YouTube: the newest [clips] of its [count] come with the catalogue, the rest by [KinoTubePages].
 * [genres] is what it is about, by the server; its clips have the same.
 */
class KinoTube(
    val id: String,
    val name: String,
    val count: Int,
    val clips: List<KinoItem>,
    val genres: List<String> = emptyList(),
) {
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
        val came = KinoReader.clipsOf(ask("tube-${tube.id}-$page.json"), tube.genres)
        val clips = (_had.value.clipsOf(tube) + came).distinctBy { it.key }
        val isWhole = came.isEmpty() || clips.size >= tube.count
        _had.update { it + (tube.id to Had(tube.count, clips, page + 1, isWhole)) }
    }

    /** Reads all of [tube] at once: for its middle, its end and a search through it. */
    suspend fun all(tube: KinoTube) = lock.withLock {
        val now = _had.value.of(tube)
        if (now?.isWhole == true) return@withLock
        val came = KinoReader.clipsOf(ask("tube-${tube.id}-all.json"), tube.genres)
        val clips = came.distinctBy { it.key }.ifEmpty { _had.value.clipsOf(tube) }
        _had.update { it + (tube.id to Had(tube.count, clips, now?.pages ?: 1, isWhole = true)) }
    }
}

/** What was read of [tube]; nothing once the channel has another number of clips: it is read anew. */
fun Map<String, KinoTubePages.Had>.of(tube: KinoTube): KinoTubePages.Had? = this[tube.id]?.takeIf { it.of == tube.count }

/** The clips of [tube] that are here. Those read before a new one came out stay under it: the page is being looked at. */
fun Map<String, KinoTubePages.Had>.clipsOf(tube: KinoTube): List<KinoItem> {
    val had = this[tube.id]?.clips.orEmpty()
    return when {
        had.isEmpty() -> tube.clips
        of(tube) != null -> had
        else -> (tube.clips + had).distinctBy { it.key }
    }
}

/**
 * The [films] and the clips of the channels that are here: a genre or a type looks through both. A clip added by hand
 * is not shown beside the same one of its channel.
 */
fun withClips(films: List<KinoItem>, tubes: List<KinoTube>, had: Map<String, KinoTubePages.Had>): List<KinoItem> {
    if (tubes.isEmpty()) return films
    val clips = tubes.flatMap(had::clipsOf).distinctBy { it.key }
    val links = clips.flatMapTo(HashSet()) { it.links }
    return films.filterNot { it.isMine && it.links.any(links::contains) } + clips
}

/** Mostly clips: their pictures lie, a film among them shows its still. */
fun areMostlyClips(items: List<KinoItem>): Boolean = items.count { it.isClip } * 2 > items.size
