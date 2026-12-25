package tv.own.owntv.features.search

/** What the search's right side does with the live picture as the cursor moves. */
internal enum class SearchPane {
    /** Nothing chosen: the pane's own picture stops. */
    STOP,

    /** The picture is not the pane's: a channel in the mini player plays on while its viewer searches. */
    LEAVE,

    /** The channel's guide alone. */
    GUIDE,

    /** The guide, and the channel's picture after a rest. */
    PLAY,
    ;

    companion object {
        /** [paneFree]: no channel or film plays full screen or in the mini player. */
        fun of(onChannel: Boolean, paneFree: Boolean, previewSetting: Boolean): SearchPane = when {
            !onChannel -> if (paneFree) STOP else LEAVE
            paneFree && previewSetting -> PLAY
            else -> GUIDE
        }
    }
}
