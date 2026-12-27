package tv.own.owntv.ui.theme

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** What becomes of what plays when the viewer leaves the app. */
enum class Leaving { STOP, WINDOW, SOUND }

/**
 * What Home does to a channel on full screen: by default it stops, as on a television; with the switch on it
 * shrinks into a corner of the screen (Picture-in-Picture) and plays on. On a phone it does so from the start, and
 * a phone can also go on with the sound alone ([sound]).
 */
object HomePrefs {
    var corner by mutableStateOf(false)
        private set
    var sound by mutableStateOf(false)
        private set

    val leaving: Leaving get() = leavingOf(corner, sound)

    private var prefs: android.content.SharedPreferences? = null

    fun init(context: Context) {
        val p = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).also { prefs = it }
        corner = p.getBoolean(KEY_CORNER, tv.own.owntv.device.Device.mobile)
        sound = p.getBoolean(KEY_SOUND, false)
    }

    fun toggle() {
        corner = !corner
        prefs?.edit()?.putBoolean(KEY_CORNER, corner)?.apply()
    }

    fun choose(leaving: Leaving) {
        corner = leaving == Leaving.WINDOW
        sound = leaving == Leaving.SOUND
        prefs?.edit()?.putBoolean(KEY_CORNER, corner)?.putBoolean(KEY_SOUND, sound)?.apply()
    }

    private const val FILE = "home_button"
    private const val KEY_CORNER = "corner"
    private const val KEY_SOUND = "sound"
}

internal fun leavingOf(corner: Boolean, sound: Boolean): Leaving = when {
    sound -> Leaving.SOUND
    corner -> Leaving.WINDOW
    else -> Leaving.STOP
}
