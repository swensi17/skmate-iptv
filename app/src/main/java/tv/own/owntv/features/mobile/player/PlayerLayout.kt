@file:Suppress("MaxLineLength")

package tv.own.owntv.features.mobile.player

/** How the player shares the window with everything else. */
internal enum class PlayerLayout {
    MINI,
    DOCK,
    PAGE,
    SIDE,
    FULL,
    ;

    /** The app around the picture stays in use. */
    val small: Boolean get() = this == MINI || this == DOCK
}

private const val SHORT_WINDOW_DP = 480f
private const val SIDE_FROM_DP = 840f

/**
 * [expanded] is the viewer's own "whole screen". A phone on its side is too short for anything but the
 * picture; a wide tablet keeps the list beside it; everything else puts the picture over the list.
 */
internal fun playerLayout(widthDp: Float, heightDp: Float, mini: Boolean, expanded: Boolean, pip: Boolean): PlayerLayout = when {
    pip -> PlayerLayout.FULL
    mini -> PlayerLayout.MINI
    expanded -> PlayerLayout.FULL
    widthDp > heightDp && heightDp < SHORT_WINDOW_DP -> PlayerLayout.FULL
    widthDp > heightDp && widthDp >= SIDE_FROM_DP -> PlayerLayout.SIDE
    else -> PlayerLayout.PAGE
}
