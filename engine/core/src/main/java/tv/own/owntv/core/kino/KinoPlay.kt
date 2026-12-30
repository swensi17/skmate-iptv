package tv.own.owntv.core.kino

import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.PlaybackProgressEntity

/** The playlist the hall's own films are said to be of: no playlist has a number below zero. */
const val KINO_SOURCE_ID = -1_000L
private const val PARTS = 1_000L
private const val KINDS = 2
private const val SECONDS_IN_MINUTE = 60
private const val SEEN = 0.95f

/** What TMDB does not know is numbered above all its films: "x" and ten digits by sixteen. */
private const val UNKNOWN = "x"
private const val UNKNOWN_FROM = 1L shl 40
private const val HEX = 16
private const val DIGITS = 10
private const val CLIP_BASE = 131

/** A film's number at TMDB; null for one that has none. */
val KinoItem.tmdbId: Int? get() = if (own == null && !key.startsWith(UNKNOWN)) key.drop(1).toIntOrNull() else null

/**
 * Under which number the place in a film of the hall is kept, beside the places in the viewer's own films: those are
 * above zero, these below. [part] counts from 0. Never change it: what was being watched would be forgotten.
 */
fun KinoItem.playId(part: Int): Long = -(playNumber * PARTS + part)

private val KinoItem.playNumber: Long
    get() = tmdbId?.let { it.toLong() * KINDS + (if (isSeries) 1 else 0) }
        ?: clipNumber.takeIf { isClip }
        ?: (UNKNOWN_FROM + (key.drop(1).toLongOrNull(HEX) ?: key.hashCode().toLong()).mod(UNKNOWN_FROM))

/** A clip has a key of letters: it cannot be read back from the number. */
private val KinoItem.clipNumber: Long get() = UNKNOWN_FROM + key.fold(0L) { sum, c -> sum * CLIP_BASE + c.code }.mod(UNKNOWN_FROM)

/** Whose [playId] a kept place is, back again: the film's key and the part. */
fun playedOf(id: Long): Pair<String, Int>? {
    if (id >= 0) return null
    val film = -id / PARTS
    val key = when {
        film >= UNKNOWN_FROM -> UNKNOWN + (film - UNKNOWN_FROM).toString(HEX).padStart(DIGITS, '0')
        film % KINDS == 1L -> "t${film / KINDS}"
        else -> "m${film / KINDS}"
    }
    return key to (-id % PARTS).toInt()
}

/** A part of the film as the player and the film's page take it. */
fun KinoItem.asMovie(part: Int = 0): MovieEntity = MovieEntity(
    id = playId(part),
    sourceId = KINO_SOURCE_ID,
    name = name,
    posterUrl = poster,
    backdropUrl = still("w1280"),
    year = year.takeIf { it > 0 },
    rating = mark,
    durationSecs = seconds.takeIf { it > 0 } ?: minutes?.takeIf { !isSeries && !isParted }?.let { it * SECONDS_IN_MINUTE },
    plot = plot.ifBlank { null },
    streamUrl = links.getOrElse(part) { links.firstOrNull().orEmpty() },
    remoteId = "$key:$part",
    canonicalTitle = name,
)

val PlaybackProgressEntity.isSeen: Boolean get() = durationMs > 0 && positionMs >= (durationMs * SEEN).toLong()
val PlaybackProgressEntity.share: Float get() = if (durationMs > 0) positionMs.toFloat() / durationMs else 0f

/** Where a film goes on: the part and the place in it; [atMs] is 0 for a part not begun. */
class KinoNext(val part: Int, val atMs: Long)

/** The part watched last while it is not over, else the one after it; over whole, the film begins anew. */
fun nextOf(item: KinoItem, places: Map<Long, PlaybackProgressEntity>): KinoNext {
    val last = item.links.indices.mapNotNull { part -> places[item.playId(part)]?.let { part to it } }
        .maxByOrNull { it.second.updatedAt } ?: return KinoNext(0, 0)
    val (part, place) = last
    return when {
        !place.isSeen -> KinoNext(part, place.positionMs)
        part < item.links.lastIndex -> KinoNext(part + 1, 0)
        else -> KinoNext(0, 0)
    }
}

/** Where the viewer is in a show of a playlist; [share] is 0 when the next episode is to be begun. */
class KinoShowPlace(val id: Long, val share: Float, val at: Long)

/** A film or a show being watched: of the hall ([item], [part]) or of a playlist, by its own item. */
class KinoGoing(val item: KinoItem, val part: Int, val share: Float, val at: Long) {
    /** The address of what goes on; a film of a playlist has only its key here. */
    internal val plays: String = item.links.getOrNull(part) ?: item.key
}

/** What of [films] was begun and is not over, the last watched first, a film once, by its channel or by hand. */
fun goingOn(
    films: List<KinoItem>,
    places: Collection<PlaybackProgressEntity>,
    shows: List<KinoShowPlace> = emptyList(),
    most: Int = 20,
): List<KinoGoing> {
    val begun = places.filter { it.positionMs > 0 && !it.isSeen }
    if (begun.isEmpty() && shows.isEmpty()) return emptyList()
    val byKey = HashMap<String, KinoItem>()
    val clips = HashMap<Long, KinoItem>()
    for (film in films) {
        if (!film.isAdult) byKey[film.key] = film
        if (film.isClip) clips[film.playId(0)] = film
    }
    val out = ArrayList<KinoGoing>()
    for (place in begun) {
        val (key, part) = clips[place.itemId]?.let { it.key to 0 }
            ?: playedOf(place.itemId) ?: (ownKey(place.itemId, isSeries = false) to 0)
        val item = byKey[key]?.takeIf { it.own != null || part in it.links.indices } ?: continue
        out += KinoGoing(item, part, place.share, place.updatedAt)
    }
    for (show in shows) byKey[ownKey(show.id, isSeries = true)]?.let { out += KinoGoing(it, 0, show.share, show.at) }
    return out.sortedByDescending { it.at }.distinctBy { it.item.key }
        .distinctBy { it.plays }.take(most)
}
