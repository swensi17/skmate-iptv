@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import tv.own.owntv.R
import tv.own.owntv.features.mobile.MobilePlayback
import tv.own.owntv.features.mobile.kit.LocalSwipeEdges
import tv.own.owntv.features.mobile.kit.MobileIconButton
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.kit.SwipeEdges
import tv.own.owntv.features.mobile.kit.felt
import tv.own.owntv.features.mobile.kit.mobileAccent
import tv.own.owntv.features.mobile.live.MobileProgramme
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.StageColors

/** The place a wide window keeps for the channel: the picture stands on it, see [onSlot]. A touch opens the whole screen. */
@Composable
internal fun DockPicture(playback: MobilePlayback, playing: Boolean, onSlot: (Rect?) -> Unit) {
    DisposableEffect(Unit) { onDispose { onSlot(null) } }
    Box(
        Modifier.fillMaxSize().background(StageColors.Ink.copy(alpha = EMPTY_ALPHA)).onGloballyPositioned { onSlot(Rect(it.positionInRoot(), it.size.toSize())) }
            .then(
                if (!playing) Modifier
                else Modifier.clickable(onClickLabel = stringResource(R.string.multiview_tile_fullscreen), role = Role.Button, onClick = felt(action = playback::whole)),
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (!playing) {
            Text(
                stringResource(R.string.mobile_dock_empty), style = MobileType.Body, color = StageColors.Muted, textAlign = TextAlign.Center,
                modifier = Modifier.padding(24.dp),
            )
        }
    }
}

private const val EMPTY_ALPHA = 0.06f

/** The channel's name, what is on, and what can be done with it without leaving the list. */
@Composable
internal fun DockTitle(playback: MobilePlayback) {
    val titles = playback.titles()
    val channel by playback.models.live.previewChannel.collectAsStateWithLifecycle()
    val favourites by playback.models.live.favoriteIds.collectAsStateWithLifecycle()
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
            Text(titles.title, style = MobileType.Heading, color = StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            titles.line?.let { Text(it, style = MobileType.Line, color = StageColors.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
        channel?.let { playing ->
            val set = playing.id in favourites
            MobileIconButton(
                OwnTVIcon.STAR, stringResource(if (set) R.string.content_remove_favourite else R.string.content_add_favourite),
                { playback.models.live.toggleFavorite(playing) }, tint = if (set) mobileAccent else StageColors.Muted, filled = set,
            )
        }
        MobileIconButton(OwnTVIcon.EXPAND, stringResource(R.string.multiview_tile_fullscreen), playback::whole)
        MobileIconButton(OwnTVIcon.CLOSE, stringResource(R.string.content_close), playback::close)
    }
}

/** The guide of the channel in the dock. Its days turn under a finger, the sections do not. */
@Composable
internal fun DockGuide(playback: MobilePlayback) {
    val channel by playback.models.live.previewChannel.collectAsStateWithLifecycle()
    CompositionLocalProvider(LocalSwipeEdges provides SwipeEdges()) {
        channel?.let { MobileProgramme(it, playback) }
    }
}
