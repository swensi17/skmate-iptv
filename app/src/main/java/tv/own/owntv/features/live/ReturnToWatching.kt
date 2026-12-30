package tv.own.owntv.features.live

/**
 * What the viewer goes back to from the channel list: with [follows] the preview only shows the row under the cursor,
 * so it is the channel [watched] full screen last; without it the one in the [pane], put there on purpose. Null until
 * something was watched, so a fresh start offers nothing.
 */
internal fun <T : Any> returnTarget(watched: T?, pane: T?, follows: Boolean): T? = when {
    watched == null -> null
    follows -> watched
    else -> pane ?: watched
}

/**
 * What counts as watched once the channels screen closes: a channel put in its [pane] by OK, though it never was on
 * full screen, else the one [watched] before. Not one only remembered from the last run ([armed] false), nor the row
 * the cursor happened to be on ([follows]).
 */
internal fun <T : Any> watchedOnLeaving(watched: T?, pane: T?, armed: Boolean, follows: Boolean): T? =
    if (armed && !follows) pane ?: watched else watched
