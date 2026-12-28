@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.live

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.ui.components.TvNotices

private const val SECOND_TAP_MS = 230L
private const val UNDO_MS = 5_000L
private const val FAVOURITE = "mobile-favourite"

/** A list where one tap opens a channel: the wait for a second one is shorter there than the system's. */
@Composable
internal fun QuickTaps(content: @Composable () -> Unit) {
    val usual = LocalViewConfiguration.current
    val quick = remember(usual) {
        object : ViewConfiguration by usual {
            override val doubleTapTimeoutMillis: Long get() = SECOND_TAP_MS
        }
    }
    CompositionLocalProvider(LocalViewConfiguration provides quick, content = content)
}

/** What two taps on a channel do. Taken off by a slip, it can be put back at once. */
@Composable
internal fun rememberFavouriteTap(live: LiveViewModel): (ChannelEntity) -> Unit {
    val removed = stringResource(R.string.tel_fav_removed)
    val back = stringResource(R.string.tel_undo)
    return remember(live, removed, back) {
        { channel ->
            val was = channel.id in live.favoriteIds.value
            live.toggleFavorite(channel)
            if (was) {
                val undo = TvNotices.Action(back) { if (channel.id !in live.favoriteIds.value) live.toggleFavorite(channel) }
                TvNotices.show(removed, channel.name, UNDO_MS, kind = FAVOURITE, action = undo, done = true)
            } else {
                // Put back by two more taps: the offer to do so is out of date.
                TvNotices.items.removeAll { it.kind == FAVOURITE }
            }
        }
    }
}

/** Says that [name] is out of the list now, with the way back beside it. */
internal fun saidHidden(title: String, name: String, back: String, undo: () -> Unit) =
    TvNotices.show(title, name, UNDO_MS, action = TvNotices.Action(back, undo), done = true)
