package tv.own.owntv.core.repository

import java.util.Locale
import tv.own.owntv.core.database.entity.SourceEntity

private const val DROPBOX = "dropbox.com"

/** Dropbox writes a new mark into the link each time it is copied, and how the file is to be opened. */
private val DROPBOX_MARKS = setOf("st", "dl", "raw")

/**
 * A playlist's address as two of them are compared: the server's name in any case, and a Dropbox link without what
 * differs from one copy of it to the next. Nothing else is touched: a word more in an address is another playlist.
 */
internal fun playlistAddress(url: String): String {
    val address = url.trim()
    val start = address.indexOf("://").takeIf { it > 0 }?.plus("://".length) ?: return address
    val end = address.indexOfAny(charArrayOf('/', '?', '#', '|'), start).takeIf { it > 0 } ?: address.length
    val server = address.substring(start, end)
    val account = server.substringBeforeLast('@', "")
    val named = server.substringAfterLast('@').lowercase(Locale.ROOT)
    val host = if (named == "www.$DROPBOX") DROPBOX else named
    val scheme = address.substring(0, start).lowercase(Locale.ROOT)
    val rest = address.substring(end)
    val isDropbox = host == DROPBOX || host.endsWith(".$DROPBOX")
    return scheme + (if (account.isEmpty()) "" else "$account@") + host + if (isDropbox) withoutMarks(rest) else rest
}

private fun withoutMarks(rest: String): String {
    val query = rest.substringAfter('?', "")
    if (query.isEmpty()) return rest.removeSuffix("?")
    val kept = query.split('&').filterNot { it.isEmpty() || it.substringBefore('=') in DROPBOX_MARKS }.sorted()
    return rest.substringBefore('?') + if (kept.isEmpty()) "" else kept.joinToString("&", "?")
}

/** The playlist among [known] that [added] is once more, or null: the same address and the same account on it. */
internal fun samePlaylist(known: List<SourceEntity>, added: SourceEntity): SourceEntity? {
    fun accountOf(source: SourceEntity) =
        source.username.orEmpty().trim() to source.mac.orEmpty().uppercase(Locale.ROOT)
    val address = playlistAddress(added.url)
    return known.firstOrNull {
        it.type == added.type && playlistAddress(it.url) == address && accountOf(it) == accountOf(added)
    }
}

/** This playlist with the address and the login it was added with again. Its name and settings stay the viewer's. */
internal fun SourceEntity.addedAgainAs(added: SourceEntity): SourceEntity = copy(
    url = added.url,
    password = added.password ?: password,
    stalkerSerialNumber = added.stalkerSerialNumber ?: stalkerSerialNumber,
    stalkerDeviceId = added.stalkerDeviceId ?: stalkerDeviceId,
    stalkerDeviceId2 = added.stalkerDeviceId2 ?: stalkerDeviceId2,
    stalkerSignature = added.stalkerSignature ?: stalkerSignature,
    userAgent = added.userAgent ?: userAgent,
    epgUrl = added.epgUrl ?: epgUrl,
    httpReferer = added.httpReferer ?: httpReferer,
    syncLive = syncLive || added.syncLive,
    syncMovies = syncMovies || added.syncMovies,
    syncSeries = syncSeries || added.syncSeries,
)
