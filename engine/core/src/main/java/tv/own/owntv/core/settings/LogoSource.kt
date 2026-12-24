package tv.own.owntv.core.settings

/** Where a channel's logo is taken from first (Settings › Channel logo source); the other place fills what it lacks. */
enum class LogoSource {
    /** A guide whose "Use this guide's channel logos" is on, then the playlist, then any other guide. */
    AUTO,

    /** The playlist's own logo; a guide's only for a channel the playlist gives none. */
    PLAYLIST,

    /** A guide's logo, by the channel's id or its name; the playlist's only where no guide has one. */
    GUIDE,
    ;

    companion object {
        fun of(stored: String?): LogoSource = entries.firstOrNull { it.name == stored } ?: AUTO
    }
}
