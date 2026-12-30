package tv.own.owntv.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.settings.RemoteShortcutAction
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.RemoteShortcutEnvironment

/** The app's search from the player's tiles: the same way in as the remote's search key. */
@Composable
internal fun searchTile(remote: RemoteShortcutEnvironment, onLeave: () -> Unit): TvBoxAction =
    TvBoxAction(
        stringResource(R.string.common_nav_search), OwnTVIcon.SEARCH,
        { onLeave(); remote.dispatch(RemoteShortcutAction.OPEN_SEARCH) },
    )

/** The media library from the player's tiles; null while the viewer has it switched off in the menu. */
@Composable
internal fun libraryTile(remote: RemoteShortcutEnvironment, onLeave: () -> Unit): TvBoxAction? =
    TvBoxAction(
        stringResource(R.string.kino_title), OwnTVIcon.KINO,
        { onLeave(); remote.dispatch(RemoteShortcutAction.OPEN_LIBRARY) },
    ).takeIf { remote.hasLibrary }
