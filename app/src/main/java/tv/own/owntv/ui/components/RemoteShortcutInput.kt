package tv.own.owntv.ui.components

import androidx.compose.runtime.staticCompositionLocalOf
import tv.own.owntv.core.settings.RemoteShortcutAction
import tv.own.owntv.core.settings.RemoteShortcutBinding

data class RemoteShortcutEnvironment(
    val enabled: Boolean = false,
    val bindings: List<RemoteShortcutBinding> = emptyList(),
    val dispatch: (RemoteShortcutAction) -> Unit = {},
    /** The menu has the media library: the player offers a way to it. */
    val hasLibrary: Boolean = false,
)

val LocalRemoteShortcuts = staticCompositionLocalOf { RemoteShortcutEnvironment() }
