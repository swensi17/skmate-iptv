@file:Suppress("MaxLineLength")

package tv.own.owntv.features.mobile.playlist

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tv.own.owntv.core.companion.ClipboardPlaylist
import tv.own.owntv.core.companion.CompanionController
import tv.own.owntv.core.companion.PlaylistInput

/** The address in the copied [text], or that of the playlist it is itself, kept on the device. */
internal suspend fun copiedPlaylist(companion: CompanionController, text: String?): String? = when (val found = ClipboardPlaylist.read(text)) {
    is ClipboardPlaylist.Link -> found.url
    is ClipboardPlaylist.Text -> withContext(Dispatchers.IO) { companion.savePlaylistText(found.content) }
    null -> null
}

/** One link of another player's, not a text that only starts like it. */
internal fun isForeignLink(text: String?): Boolean =
    text != null && text.trim().none(Char::isWhitespace) && PlaylistInput.isForeign(text)
