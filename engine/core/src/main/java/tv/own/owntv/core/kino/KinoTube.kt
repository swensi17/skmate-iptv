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
    /** The films the author put here; they stand before the clips. */
    val films: List<KinoItem> = emptyList(),
    /** The channel as the server has it, when this is what is left of it without YouTube. */
    private val whole: KinoTube? = null,
) {
    internal val source: KinoTube get() = whole ?: this
    internal val isCut: Boolean get() = whole != null

    /** What plays without YouTube is known of the clips that are here alone: of a longer channel there is no number. */
    val isCounted: Boolean get() = !isCut || !hasMore

    /** Where YouTube is closed; null: nothing is left. */
    internal fun whereClosed(): KinoTube? {
        val open = clips.mapNotNull { it.whereClosed }
        val own = films.mapNotNull { it.whereClosed }
        if (open.isEmpty() && own.isEmpty()) return null
        return KinoTube(id, name, open.size + (count - clips.size).coerceAtLeast(0), open, genres, own, whole = this)
    }

    val hasMore: Boolean get() = count > clips.size

    /** All that is in it. */
    val size: Int get() = count + films.size

    /** Another number of clips, or another one first, and what was read of it is of another time. */
    internal val likeness: String get() = "$count|${clips.firstOrNull()?.key}"
}

/**
 * The clips of channels read so far, kept while the app runs: Back to a channel shows them at once. [ask] reads a page
 * of the server by name.
 */
class KinoTubePages(private val ask: suspend (String) -> String) {
    /** The first [pages] pages of a channel that was like [of] then ([KinoTube.likeness]). */
    class Had(val of: String, val clips: List<KinoItem>, val pages: Int, val isWhole: Boolean)

    private val lock = Mutex()
    private val _had = MutableStateFlow<Map<String, Had>>(emptyMap())
    val had: StateFlow<Map<String, Had>> = _had.asStateFlow()

    /** Reads the next page of a channel; one that did not come is asked for again the next time. */
    suspend fun more(of: KinoTube) = lock.withLock {
        val tube = of.source
        val now = _had.value.of(tube)
        if (now?.isWhole == true) return@withLock
        val page = now?.pages ?: 0
        val came = KinoReader.clipsOf(ask("tube-${tube.id}-$page.json"), tube.genres, tube.name)
        val clips = (_had.value.clipsOf(tube) + came).distinctBy { it.key }
        val isWhole = came.isEmpty() || clips.size >= tube.count
        _had.update { it + (tube.id to Had(tube.likeness, clips, page + 1, isWhole)) }
    }

    /** Reads all of a channel at once: for its middle, its end and a search through it. */
    suspend fun all(of: KinoTube) = lock.withLock {
        val tube = of.source
        val now = _had.value.of(tube)
        if (now?.isWhole == true) return@withLock
        val came = KinoReader.clipsOf(ask("tube-${tube.id}-all.json"), tube.genres, tube.name)
        val clips = came.distinctBy { it.key }.ifEmpty { _had.value.clipsOf(tube) }
        _had.update { it + (tube.id to Had(tube.likeness, clips, now?.pages ?: 1, isWhole = true)) }
    }
}

/** What was read of [tube]; nothing once the channel has changed: it is read anew. */
fun Map<String, KinoTubePages.Had>.of(tube: KinoTube): KinoTubePages.Had? = this[tube.id]?.takeIf { it.of == tube.source.likeness }

/** Nothing of [tube] is left to read. */
fun Map<String, KinoTubePages.Had>.isWhole(tube: KinoTube): Boolean = !tube.hasMore || of(tube)?.isWhole == true

/**
 * The clips of [tube] that are here. Those read before a new one came out stay under it: the page is being looked at.
 * Once the author filled the category anew, they are of no use. Where YouTube is closed only what plays is given.
 */
fun Map<String, KinoTubePages.Had>.clipsOf(tube: KinoTube): List<KinoItem> =
    if (tube.isCut) allOf(tube.source).mapNotNull { it.whereClosed } else allOf(tube)

private fun Map<String, KinoTubePages.Had>.allOf(tube: KinoTube): List<KinoItem> {
    val had = this[tube.id]?.clips.orEmpty()
    return when {
        had.isEmpty() || !tube.hasMore -> tube.clips
        of(tube) != null -> had
        had.none { it.key == tube.clips.last().key } -> tube.clips
        else -> (tube.clips + had).distinctBy { it.key }
    }
}

/** All of [tube] that is here: the author's films, then the clips. */
fun Map<String, KinoTubePages.Had>.shelfOf(tube: KinoTube): List<KinoItem> =
    if (tube.films.isEmpty()) clipsOf(tube) else tube.films + clipsOf(tube)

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
