package tv.own.owntv.ui.theme

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.ChannelPlaces

/**
 * How channels are numbered in a list: by the playlist (its own numbers, one run for every group) or from one
 * in each group. In the second mode the number on a row is its place in the list shown, and dialling a number
 * on the remote picks that place in the list being watched. Favourites are always numbered so.
 */
object NumberingPrefs {
    var perCategory by mutableStateOf(false)
        private set

    private var prefs: android.content.SharedPreferences? = null

    fun init(context: Context) {
        val p = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).also { prefs = it }
        perCategory = p.getBoolean(KEY_PER_CATEGORY, false)
    }

    fun toggle() {
        perCategory = !perCategory
        prefs?.edit()?.putBoolean(KEY_PER_CATEGORY, perCategory)?.apply()
    }

    /** Whether a number is a place in the list [key]. */
    fun byPlace(key: LiveKey?): Boolean = perCategory || key == LiveKey.Favorites

    /** Favourites carry their places as numbers into the player's lists; other lists number themselves. */
    fun placed(list: List<ChannelEntity>, key: LiveKey?): List<ChannelEntity> =
        if (key == LiveKey.Favorites) list.mapIndexed { i, c -> c.copy(number = i + 1) } else list

    /** The channel as the list [key] shows it: with its place in [places] as the number when numbered by place. */
    internal fun numbered(channel: ChannelEntity?, places: ChannelPlaces, key: LiveKey? = null): ChannelEntity? {
        if (channel == null || !byPlace(key)) return channel
        val place = places.of(channel.id)
        return if (place >= 0) channel.copy(number = place + 1) else channel
    }

    /** [numbered], counted when the channel, its list or the setting changes and not whenever the screen is drawn. */
    @Composable
    internal fun rememberNumbered(
        channel: ChannelEntity?,
        places: ChannelPlaces,
        key: LiveKey? = null,
    ): ChannelEntity? = remember(channel, places, byPlace(key)) { numbered(channel, places, key) }

    private const val FILE = "numbering"
    private const val KEY_PER_CATEGORY = "per_category"
}
