package tv.own.owntv.features.mobile.player

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** How far a finger goes for the same change of brightness and volume. The names are stored: add, never rename. */
@Suppress("MagicNumber")
internal enum class DragSpeed(val factor: Float) { SLOW(0.6f), NORMAL(1f), FAST(1.7f) }

/** The viewer's own player on this phone: its brightness, how long its buttons stay, how quick its swipes are. */
internal object ScreenPrefs {
    private const val FILE = "phone_player"
    private const val KEY_OWN = "own_brightness"
    private const val KEY_LEVEL = "brightness"
    private const val KEY_HIDE = "hide_secs"
    private const val KEY_SPEED = "drag_speed"
    private const val USUAL_LEVEL = 0.6f
    private const val USUAL_HIDE = 4

    @Suppress("MagicNumber")
    val HideChoices = listOf(2, 4, 6, 10, 20)
    private var prefs: SharedPreferences? = null

    /** The full screen has a brightness of its own, else it takes the phone's. */
    var ownBrightness by mutableStateOf(false)
        private set
    var brightness by mutableFloatStateOf(USUAL_LEVEL)
        private set
    var hideSecs by mutableIntStateOf(USUAL_HIDE)
        private set
    var dragSpeed by mutableStateOf(DragSpeed.NORMAL)
        private set

    fun init(context: Context) {
        if (prefs != null) return
        val file = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).also { prefs = it }
        ownBrightness = file.getBoolean(KEY_OWN, false)
        brightness = file.getFloat(KEY_LEVEL, USUAL_LEVEL).coerceIn(0f, 1f)
        hideSecs = file.getInt(KEY_HIDE, USUAL_HIDE).takeIf { it in HideChoices } ?: USUAL_HIDE
        dragSpeed = DragSpeed.entries.firstOrNull { it.name == file.getString(KEY_SPEED, null) } ?: DragSpeed.NORMAL
    }

    fun useOwnBrightness(on: Boolean) {
        ownBrightness = on
        prefs?.edit()?.putBoolean(KEY_OWN, on)?.apply()
    }

    fun keepBrightness(level: Float) {
        brightness = level.coerceIn(0f, 1f)
        prefs?.edit()?.putFloat(KEY_LEVEL, brightness)?.apply()
    }

    fun hideAfter(secs: Int) {
        hideSecs = secs
        prefs?.edit()?.putInt(KEY_HIDE, secs)?.apply()
    }

    fun dragAt(speed: DragSpeed) {
        dragSpeed = speed
        prefs?.edit()?.putString(KEY_SPEED, speed.name)?.apply()
    }
}
