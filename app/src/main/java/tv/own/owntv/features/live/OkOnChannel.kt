package tv.own.owntv.features.live

/**
 * Whether OK on a channel of a list only shows it in the small window beside the list. The next OK, on the channel
 * already [there], opens it full screen. [chosen] is the setting; until it is touched the window comes first only
 * where resting on a row does not tune ([autoSwitch] off). Without a [window] there is nowhere to show it.
 */
internal fun okShowsInWindow(chosen: Boolean?, autoSwitch: Boolean, window: Boolean, there: Boolean): Boolean =
    window && !there && (chosen ?: !autoSwitch)
