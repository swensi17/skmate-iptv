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
