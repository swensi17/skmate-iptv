package tv.own.owntv.ui.theme

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * How the channels screen draws its list: as rows, as short rows, or as tiles, and how many channels it
 * shows at once ([rows], 0 = as many as the screen takes with the usual row). Read by the list and the settings.
 */
object ChannelViewPrefs {
    const val LIST = 0
    const val COMPACT = 1
    const val TILES = 2

    /** The numbers of channels on screen the setting steps through; 0 keeps the usual row. */
    val rowChoices = intArrayOf(0, 5, 7, 10, 15, 20)

    var mode by mutableIntStateOf(LIST)
        private set
    var rows by mutableIntStateOf(0)
        private set

    /** The programme is the large line of a channel's row, and the channel's name the small one. */
    var programmeFirst by mutableStateOf(false)
        private set

    private var prefs: android.content.SharedPreferences? = null

    fun init(context: Context) {
        val p = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).also { prefs = it }
        mode = p.getInt(KEY_MODE, LIST).coerceIn(LIST, TILES)
        programmeFirst = p.getBoolean(KEY_PROGRAMME, false)
        rows = p.getInt(KEY_ROWS, 0).takeIf { it in rowChoices } ?: 0
        // The app went down right after its start more than once: the usual list, so the viewer gets in.
        if (EarlyCrashes.takeRepeated(context)) {
            mode = LIST
            rows = 0
            p.edit().remove(KEY_MODE).remove(KEY_ROWS).apply()
        }
    }

    fun nextMode() {
        mode = (mode + 1) % MODES
        prefs?.edit()?.putInt(KEY_MODE, mode)?.apply()
    }

    fun nextRows() {
        chooseRows(rowChoices[(rowChoices.indexOf(rows) + 1) % rowChoices.size])
    }

    /** [count] is one of [rowChoices]. */
    fun chooseRows(count: Int) {
        rows = count
        prefs?.edit()?.putInt(KEY_ROWS, rows)?.apply()
    }

    fun switchProgrammeFirst() {
        programmeFirst = !programmeFirst
        prefs?.edit()?.putBoolean(KEY_PROGRAMME, programmeFirst)?.apply()
    }

    /** Tiles across for [rows] channels on screen: three to five, so a tile keeps room for a name. */
    fun columns(shown: Int): Int = when {
        shown <= 6 -> 3
        shown <= 12 -> 4
        else -> 5
    }

    /** Channels in one item of the list: a row of tiles holds several, a row of the list is one channel. */
    val perItem: Int get() = if (mode == TILES) columns(shownTiles) else 1

    /** Channels on screen as tiles, with the usual number when none is chosen. */
    val shownTiles: Int get() = if (rows > 0) rows else TILES_AUTO

    private const val TILES_AUTO = 12
    private const val MODES = 3
    private const val FILE = "channel_view"
    private const val KEY_MODE = "mode"
    private const val KEY_ROWS = "rows"
    private const val KEY_PROGRAMME = "programme_first"
}
