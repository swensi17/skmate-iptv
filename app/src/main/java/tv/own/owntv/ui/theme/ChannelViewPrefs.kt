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

    /** The choices stored here and their usual values. */
    val usual: Map<String, Any> get() = mapOf(KEY_MODE to LIST, KEY_ROWS to 0, KEY_PROGRAMME to false)

    fun init(context: Context) {
        val p = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).also { prefs = it }
        mode = p.getInt(KEY_MODE, LIST).coerceIn(LIST, TILES)
        if (mode != TILES && !p.contains(KEY_LINES)) p.edit().putInt(KEY_LINES, mode).apply()
        programmeFirst = p.getBoolean(KEY_PROGRAMME, false)
        rows = p.getInt(KEY_ROWS, 0).takeIf { it in rowChoices } ?: 0
    }

    fun nextMode() = use((mode + 1) % MODES)

    /** Tiles, or the rows as they were before them. */
    fun useTiles(on: Boolean) {
        if (on == (mode == TILES)) return
        use(if (on) TILES else prefs?.getInt(KEY_LINES, LIST) ?: LIST)
    }

    private fun use(next: Int) {
        mode = next
        val edit = prefs?.edit()?.putInt(KEY_MODE, next) ?: return
        if (next != TILES) edit.putInt(KEY_LINES, next)
        edit.apply()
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
    const val FILE = "channel_view"
    private const val KEY_MODE = "mode"
    private const val KEY_ROWS = "rows"

    /** Which rows, long or short, were there before the tiles. */
    private const val KEY_LINES = "lines"
    private const val KEY_PROGRAMME = "programme_first"
}
