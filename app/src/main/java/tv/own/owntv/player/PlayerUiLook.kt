package tv.own.owntv.player

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import tv.own.owntv.core.uispec.BarLook
import tv.own.owntv.core.uispec.ControlLook

/**
 * The look an AI assistant set for the player's bar (see core's UiSpec), handed down to the tiles. Empty values mean
 * the app's own look, so with no spec nothing here changes anything.
 */
internal val LocalBarLook = compositionLocalOf { BarLook() }
internal val LocalControlLook = compositionLocalOf { ControlLook() }

/** `#RRGGBB` (already checked by the spec) as a colour, or null. */
internal fun String?.asColor(): Color? = this?.let { runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull() }
