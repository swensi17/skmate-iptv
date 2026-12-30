package tv.own.owntv.core.settings

/** The remote's own five keys, pressed or held, as the full-screen player reads them with its controls hidden. */
enum class LiveKey {
    OK,
    UP,
    DOWN,
    LEFT,
    RIGHT,
    OK_LONG,
    UP_LONG,
    DOWN_LONG,
    LEFT_LONG,
    RIGHT_LONG,

    BACK,

    /** Closes the app until the viewer gives it a job; over a channel only, everywhere else it always closes the app. */
    BACK_LONG,
    ;

    /** The same key pressed briefly. */
    val short: LiveKey
        get() = when (this) {
            OK_LONG -> OK
            UP_LONG -> UP
            DOWN_LONG -> DOWN
            LEFT_LONG -> LEFT
            RIGHT_LONG -> RIGHT
            BACK_LONG -> BACK
            else -> this
        }

    val isLong: Boolean get() = short != this

    /** The same key held; itself where holding has no job to choose. */
    val long: LiveKey get() = entries.firstOrNull { it.isLong && it.short == short } ?: this
}

/** What one of those keys does while a channel plays full screen. */
enum class LiveKeyAction {
    /** The channel's info line and the player's tiles. */
    INFO,
    CHANNEL_LIST,
    HISTORY,

    /** The guide on the channel being watched, its archive included. */
    GUIDE,
    NEXT_CHANNEL,
    PREVIOUS_CHANNEL,

    /** Back to the channel watched before this one. */
    LAST_CHANNEL,

    /** Back in time where the channel keeps an archive; without one the key keeps its usual job. */
    REWIND,
    FORWARD,
    PLAY_PAUSE,

    /** The programme on air, its whole description. */
    DESCRIPTION,

    /** The channel's stream opened anew, without waiting for the player to notice it stalled. */
    RESTART,

    /** The TV's own volume, for remotes that have no buttons for it. */
    VOLUME_UP,
    VOLUME_DOWN,
    MUTE,
    FAVORITE,
    RECORD,
    AUDIO,
    SUBTITLES,
    QUALITY,
    ASPECT,
    STREAM_INFO,
    SLEEP_TIMER,
    MULTIVIEW,
    GO_LIVE,
    MINI_PLAYER,
    AUDIO_ONLY,
    SEARCH,
    SETTINGS,
    PLAYLISTS,
    RECORDINGS,

    /** The media library: films and series. */
    LIBRARY,

    /** A held key with no job of its own: it does what a short press does, over and over where that repeats. */
    AS_PRESS,
    NOTHING,

    /** Out of the player, back to the screen it was opened from. */
    LEAVE,

    /** Held Back's usual job. */
    CLOSE_APP,
}

/**
 * The viewer's choice per key. A key left alone does what it always did, including the older
 * "left and right rewind" switch, so nobody's remote changes under them by an update.
 */
data class LiveKeyMap(private val chosen: Map<LiveKey, LiveKeyAction> = emptyMap()) {
    operator fun get(key: LiveKey): LiveKeyAction = chosen[key] ?: defaultFor(key)

    /** Whether the viewer picked something other than the key's usual job. */
    fun isCustom(key: LiveKey): Boolean = chosen[key]?.let { it != defaultFor(key) } ?: false

    fun with(key: LiveKey, action: LiveKeyAction): LiveKeyMap =
        LiveKeyMap(if (action == defaultFor(key)) chosen - key else chosen + (key to action))

    /**
     * The older "left and right rewind" switch, written as the jobs it stands for. Left beside the map it won over
     * the usual job of those two keys, so giving ◀ its usual list back was taken and changed nothing.
     */
    fun withRewinds(on: Boolean): LiveKeyMap =
        if (on) LiveKeyMap(mapOf(LiveKey.LEFT to LiveKeyAction.REWIND, LiveKey.RIGHT to LiveKeyAction.FORWARD) + chosen) else this

    fun encode(): String = chosen.entries.sortedBy { it.key.ordinal }.joinToString(",") { "${it.key.name}=${it.value.name}" }

    companion object {
        val DEFAULT = LiveKeyMap()

        fun defaultFor(key: LiveKey): LiveKeyAction = when (key) {
            LiveKey.OK -> LiveKeyAction.INFO
            LiveKey.UP -> LiveKeyAction.NEXT_CHANNEL
            LiveKey.DOWN -> LiveKeyAction.PREVIOUS_CHANNEL
            LiveKey.LEFT -> LiveKeyAction.CHANNEL_LIST
            LiveKey.RIGHT -> LiveKeyAction.HISTORY
            LiveKey.BACK -> LiveKeyAction.LEAVE
            LiveKey.BACK_LONG -> LiveKeyAction.CLOSE_APP
            else -> LiveKeyAction.AS_PRESS
        }

        /** Unknown keys and actions (a newer backup, a typo) are dropped; the rest is kept. */
        fun decode(raw: String?): LiveKeyMap = LiveKeyMap(
            raw.orEmpty().split(',').mapNotNull { part ->
                val (k, v) = part.split('=').takeIf { it.size == 2 } ?: return@mapNotNull null
                val key = LiveKey.entries.firstOrNull { it.name == k.trim() } ?: return@mapNotNull null
                val action = LiveKeyAction.entries.firstOrNull { it.name == v.trim() } ?: return@mapNotNull null
                key to action
            }.filter { (key, action) -> action != LiveKeyAction.AS_PRESS || (key.isLong && key != LiveKey.BACK_LONG) }.toMap(),
        )
    }
}
