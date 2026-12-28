@file:Suppress("MaxLineLength")

package tv.own.owntv.features.mobile.playlist

import tv.own.owntv.core.companion.PlaylistInput
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.core.settings.PlaylistRefresh
import tv.own.owntv.core.stalker.StalkerClient

/** What the form holds, whichever kind of playlist it is. */
internal data class PlaylistDraft(
    val type: SourceType = SourceType.M3U,
    val name: String = "",
    val address: String = "",
    val login: String = "",
    val password: String = "",
    val mac: String = "",
    val guide: String = "",
    val userAgent: String = "",
    val refresh: PlaylistRefresh = PlaylistRefresh.OFF,
    val movies: Boolean = true,
    val series: Boolean = true,
) {
    /** Already on the device, from a file or copied text: there is no link to show. */
    val saved: Boolean get() = address.startsWith("/")

    /** The MAC address was typed, but is not one. */
    val macWrong: Boolean get() = type == SourceType.STALKER && mac.isNotBlank() && StalkerClient.canonicalizeMac(mac) == null

    /** Another player's own link: no playlist comes from it. A portal's address has its own rules. */
    val foreign: Boolean get() = type != SourceType.STALKER && !saved && PlaylistInput.isForeign(address)

    /** Nothing left to fill in. [editing]: a saved password stays when its field is empty, and an address that works is not judged. */
    fun complete(editing: Boolean): Boolean = address.isNotBlank() && (editing || !foreign) && when (type) {
        SourceType.M3U -> true
        SourceType.XTREAM -> login.isNotBlank() && (editing || password.isNotBlank())
        SourceType.STALKER -> StalkerClient.canonicalizeMac(mac) != null
        else -> true
    }
}

/** What a picked file calls the playlist: its name without the ending. */
internal fun playlistNameOf(file: String?): String = file.orEmpty().substringAfterLast('/').substringBeforeLast('.').trim()

internal fun SourceEntity.asDraft(refresh: PlaylistRefresh) = PlaylistDraft(
    type = type, name = name, address = url.orEmpty(), login = username.orEmpty(), mac = mac.orEmpty(),
    guide = epgUrl.orEmpty(), userAgent = userAgent.orEmpty(), refresh = refresh, movies = syncMovies, series = syncSeries,
)
