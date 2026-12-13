package tv.own.owntv.ui.theme

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/** How the archive mark on a channel looks and what colour it is. Read by the rows and the settings. */
object ArchiveTagPrefs {
    const val FULL = 0
    const val WORD = 1
    const val CLOCK = 2
    const val OFF = 3

    const val BLUE = 0
    const val GREY = 1
    const val PLAIN = 2

    var look by mutableIntStateOf(FULL)
        private set
    var color by mutableIntStateOf(BLUE)
        private set

    private var prefs: android.content.SharedPreferences? = null

    fun init(context: Context) {
        val p = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).also { prefs = it }
        look = p.getInt(KEY_LOOK, FULL).coerceIn(FULL, OFF)
        color = p.getInt(KEY_COLOR, BLUE).coerceIn(BLUE, PLAIN)
    }

    fun nextLook() {
        look = (look + 1) % (OFF + 1)
        prefs?.edit()?.putInt(KEY_LOOK, look)?.apply()
    }

    fun nextColor() {
        color = (color + 1) % (PLAIN + 1)
        prefs?.edit()?.putInt(KEY_COLOR, color)?.apply()
    }

    private const val FILE = "archive_tag"
    private const val KEY_LOOK = "look"
    private const val KEY_COLOR = "color"
}
