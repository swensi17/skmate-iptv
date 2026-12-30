package tv.own.owntv.features.shell

import tv.own.owntv.core.nav.MainSection

/** What a line of the side menu does while the picture is on full screen. */
internal enum class MenuOverPicture {
    /** The screen the picture was opened from: the menu closes, the picture stays. */
    STAY,

    /** The guide lies over the picture, as the player's own tile opens it. */
    GUIDE_OVER,

    /** The picture waits in its corner, as for the player's tiles and the remote's keys; Back brings it back. */
    DOCK,

    /** The picture closes; Back out of the section opens it again. */
    CLOSE,
}

/**
 * The side menu and the player's row of tiles open one thing one way. [live]: a channel plays, not a film; [onAir]: and
 * not a programme out of its archive, which the guide over the picture knows nothing of.
 */
internal fun menuOverPicture(
    section: MainSection,
    selected: MainSection,
    live: Boolean,
    onAir: Boolean,
): MenuOverPicture = when {
    section == selected -> MenuOverPicture.STAY
    section == MainSection.MORE || section == MainSection.SETTINGS -> MenuOverPicture.DOCK
    section == MainSection.EPG && onAir -> MenuOverPicture.GUIDE_OVER
    live && section != MainSection.LIVE_TV -> MenuOverPicture.DOCK
    else -> MenuOverPicture.CLOSE
}
