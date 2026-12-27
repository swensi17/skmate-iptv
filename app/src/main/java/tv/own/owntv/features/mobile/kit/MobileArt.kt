@file:Suppress("FunctionNaming")

package tv.own.owntv.features.mobile.kit

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tv.own.owntv.R

/** The pictures over an empty page or a failure: one set, drawn for a light page and a dark one alike. */
internal enum class MobileArt(@DrawableRes val picture: Int) {
    SIGNAL(R.drawable.art_signal),
    CHANNELS(R.drawable.art_channels),
    FILMS(R.drawable.art_films),
    SHOWS(R.drawable.art_shows),
    SEARCH(R.drawable.art_search),
    RECORDINGS(R.drawable.art_recordings),
    GUIDE(R.drawable.art_guide),
    PLAYLIST(R.drawable.art_playlist),
    LINK(R.drawable.art_link),
    UPDATE(R.drawable.art_update),
    ARCHIVE(R.drawable.art_archive),
}

@Composable
internal fun MobileArtwork(art: MobileArt, size: Dp = 168.dp) {
    Image(painterResource(art.picture), contentDescription = null, Modifier.size(size))
}
