package tv.own.owntv.features.drm

import android.content.Context
import tv.own.owntv.R
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.live.serialize
import tv.own.owntv.player.PlaybackFailure
import tv.own.owntv.player.ZoomMode
import tv.own.owntv.player.describe

/** What the shell does for the design. */
internal interface DrmActions {
    /** The channel opens: the player takes the whole screen. */
    fun watch()
    fun picture(box: DrmBox?)
    fun playlist(id: Long)
    fun reload()
    fun settings(playlists: Boolean)
    fun search()

    /** The app's own look is back on the screen. */
    fun left()
    fun exit()
}

/** What the design's screen goes by to put the page away and to bring it back. */
internal interface DrmWatch {
    /** What the picture does now, whether there is a page to tell or not. */
    fun plays(p: DrmPlay)

    /** A page of the design stands over the picture, or nothing does. */
    fun over(on: Boolean)

    /** The page has its lists: the keys mean something to it. */
    fun listed()
}

/** [actions] as they are at the moment of asking, and what the design's own screen does itself. */
internal class DrmHands(
    val actions: () -> DrmActions,
    val ready: () -> Unit,
    val failed: (String) -> Unit,
    val leave: () -> Unit,
    val watch: DrmWatch,
    /** The design was used before its settings were written down: it opens as it did in 2.9.20. */
    val known: Boolean,
)

/** What the shell knows and the design shows. */
internal data class DrmShell(
    val playlists: List<DrmPlaylist> = emptyList(),
    val loading: Boolean = false,
    val playing: Boolean = false,
)

/** The app's words the page is given ready-made. */
internal class DrmWords(private val context: Context) {
    val language: String get() = context.resources.configuration.locales[0].toLanguageTag()

    operator fun get(id: Int): String = context.getString(id)

    /** As [tv.own.owntv.player.label]: "135%%" is formatted into one percent sign. */
    fun zoom(mode: ZoomMode): String = context.getString(mode.labelRes, mode.name)

    fun failure(f: PlaybackFailure): String = f.describe { id, args -> context.getString(id, *args.toTypedArray()) }

    fun category(key: LiveKey): String = get(
        when (key) {
            LiveKey.Favorites -> R.string.content_category_favorites
            LiveKey.History -> R.string.content_category_history
            LiveKey.Catchup -> R.string.content_catchup
            else -> R.string.content_category_all_channels
        },
    )
}

internal const val DRM_ALL = "~all"

/** The design's own names for the fixed categories, as the contract has them; a folder by its stored key. */
internal fun LiveKey.drmCode(): String = when (this) {
    LiveKey.All -> DRM_ALL
    LiveKey.Favorites -> "~fav"
    LiveKey.History -> "~recent"
    LiveKey.Catchup -> "~archive"
    else -> serialize()
}
