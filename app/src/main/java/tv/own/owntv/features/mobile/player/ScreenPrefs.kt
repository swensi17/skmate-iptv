package tv.own.owntv.features.mobile.player

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import tv.own.owntv.core.backup.ProfilePrefs

/** How far a finger goes for the same change of brightness and volume. The names are stored: add, never rename. */
@Suppress("MagicNumber")
internal enum class DragSpeed(val factor: Float) { SLOW(0.6f), NORMAL(1f), FAST(1.7f) }

/** How an open player holds the screen: as the phone is turned, always upright or always on its side. The names are stored. */
internal enum class ScreenTurn { AUTO, UPRIGHT, SIDEWAYS }

/** A profile's own player on this phone: its brightness, how long its buttons stay, its swipes and its turn. */
internal object ScreenPrefs {
    private const val FILE = "phone_player"
    private const val KEY_OWN = "own_brightness"
    private const val KEY_LEVEL = "brightness"
    private const val KEY_HIDE = "hide_secs"
    private const val KEY_SPEED = "drag_speed"
    private const val KEY_TURN = "turn"
    private const val USUAL_LEVEL = 0.6f
    private const val USUAL_HIDE = 4

    @Suppress("MagicNumber")
    val HideChoices = listOf(2, 4, 6, 10, 20)
    private var prefs: ProfilePrefs? = null

    /** The full screen has a brightness of its own, else it takes the phone's. */
    var ownBrightness by mutableStateOf(false)
        private set
    var brightness by mutableFloatStateOf(USUAL_LEVEL)
        private set
    var hideSecs by mutableIntStateOf(USUAL_HIDE)
        private set
    var dragSpeed by mutableStateOf(DragSpeed.NORMAL)
        private set
    var turn by mutableStateOf(ScreenTurn.AUTO)
        private set

    /** Reads what [profile] chose. */
    fun use(context: Context, profile: Long) {
        val file = ProfilePrefs(context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE), profile)
        prefs = file
        ownBrightness = file.bool(KEY_OWN, false)
        brightness = file.float(KEY_LEVEL, USUAL_LEVEL).coerceIn(0f, 1f)
        hideSecs = file.int(KEY_HIDE, USUAL_HIDE).takeIf { it in HideChoices } ?: USUAL_HIDE
        dragSpeed = DragSpeed.entries.firstOrNull { it.name == file.string(KEY_SPEED) } ?: DragSpeed.NORMAL
        turn = ScreenTurn.entries.firstOrNull { it.name == file.string(KEY_TURN) } ?: ScreenTurn.AUTO
    }

    fun useOwnBrightness(on: Boolean) {
        ownBrightness = on
        prefs?.put(KEY_OWN, on)
    }

    fun keepBrightness(level: Float) {
        brightness = level.coerceIn(0f, 1f)
        prefs?.put(KEY_LEVEL, brightness)
    }

    fun hideAfter(secs: Int) {
        hideSecs = secs
        prefs?.put(KEY_HIDE, secs)
    }

    fun dragAt(speed: DragSpeed) {
        dragSpeed = speed
        prefs?.put(KEY_SPEED, speed.name)
    }

    fun turnTo(way: ScreenTurn) {
        turn = way
        prefs?.put(KEY_TURN, way.name)
    }
}
