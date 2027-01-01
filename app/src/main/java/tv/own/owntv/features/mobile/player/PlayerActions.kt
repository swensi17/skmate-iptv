@file:Suppress("MatchingDeclarationName", "MaxLineLength")

package tv.own.owntv.features.mobile.player

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import tv.own.owntv.core.backup.ProfilePrefs
import tv.own.owntv.features.mobile.player.PlayerAction.BACK
import tv.own.owntv.features.mobile.player.PlayerAction.BRIGHTNESS
import tv.own.owntv.features.mobile.player.PlayerAction.CHANNELS
import tv.own.owntv.features.mobile.player.PlayerAction.CONTROLS
import tv.own.owntv.features.mobile.player.PlayerAction.FORWARD
import tv.own.owntv.features.mobile.player.PlayerAction.GUIDE
import tv.own.owntv.features.mobile.player.PlayerAction.NEXT
import tv.own.owntv.features.mobile.player.PlayerAction.NOTHING
import tv.own.owntv.features.mobile.player.PlayerAction.PAUSE
import tv.own.owntv.features.mobile.player.PlayerAction.PREVIOUS
import tv.own.owntv.features.mobile.player.PlayerAction.SWITCH
import tv.own.owntv.features.mobile.player.PlayerAction.VOLUME
import tv.own.owntv.features.mobile.player.PlayerAction.WIND

/** What a touch on the picture can be told to do. The names are stored: add, never rename. */
internal enum class PlayerAction { NOTHING, CONTROLS, CHANNELS, PREVIOUS, NEXT, PAUSE, BACK, FORWARD, GUIDE, WIND, SWITCH, VOLUME, BRIGHTNESS }

private val OnTap = listOf(CONTROLS, CHANNELS, PREVIOUS, NEXT, PAUSE, BACK, FORWARD, GUIDE, NOTHING)
private val Sideways = listOf(PREVIOUS, NEXT, WIND, CONTROLS, CHANNELS, PAUSE, GUIDE, NOTHING)
private val UpDown = listOf(BRIGHTNESS, VOLUME, SWITCH, NOTHING)

/** A touch that can be told what to do, with what it does [usual]ly. The names are stored: add, never rename. */
internal enum class PlayerGesture(val usual: PlayerAction, val options: List<PlayerAction>) {
    TAP_LEFT(CONTROLS, OnTap),
    TAP_CENTER(CONTROLS, OnTap),
    TAP_RIGHT(CONTROLS, OnTap),
    DOUBLE_LEFT(BACK, OnTap),
    DOUBLE_CENTER(PAUSE, OnTap),
    DOUBLE_RIGHT(FORWARD, OnTap),
    SWIPE_LEFT(PREVIOUS, Sideways),
    SWIPE_RIGHT(NEXT, Sideways),
    UP_DOWN_LEFT(BRIGHTNESS, UpDown),
    UP_DOWN_CENTER(SWITCH, UpDown),
    UP_DOWN_RIGHT(VOLUME, UpDown),
}

/** What the viewer told each touch to do; each profile has its own. */
internal object GesturePrefs {
    private const val FILE = "phone_gestures"
    private val chosen = mutableStateMapOf<PlayerGesture, PlayerAction>()
    private var prefs: ProfilePrefs? = null
    val changed: Boolean get() = chosen.isNotEmpty()

    /** Reads what [profile] chose. */
    fun use(context: Context, profile: Long) {
        val file = ProfilePrefs(context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE), profile)
        prefs = file
        chosen.clear()
        PlayerGesture.entries.forEach { gesture ->
            val stored = gesture.options.firstOrNull { it.name == file.string(gesture.name) }
            if (stored != null && stored != gesture.usual) chosen[gesture] = stored
        }
    }

    fun of(gesture: PlayerGesture): PlayerAction = chosen[gesture] ?: gesture.usual

    fun set(gesture: PlayerGesture, action: PlayerAction) {
        if (action == gesture.usual) chosen.remove(gesture) else chosen[gesture] = action
        // The usual is kept too: it may differ from what the phone had for everyone.
        prefs?.put(gesture.name, action.name)
    }

    fun reset() = PlayerGesture.entries.forEach { set(it, it.usual) }
}
