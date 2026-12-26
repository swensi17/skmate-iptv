package tv.own.owntv.core.settings

/** The tiles under a channel playing full screen (TV-box look), in their usual order. */
enum class PlayerTile {
    GUIDE,
    CHANNEL_LIST,
    HISTORY,
    PREVIOUS_CHANNEL,
    FAVORITE,
    RECORD,
    AUDIO,
    QUALITY,
    SUBTITLES,
    SETTINGS,
    MINI_PLAYER,
    MULTIVIEW,
    AUDIO_ONLY,
    SLEEP_TIMER,
    ASPECT,
    SEARCH,
    EXIT,
}

/**
 * The viewer's order of the player's tiles and the ones taken away. A tile a newer version adds and the
 * saved order does not name goes after the named ones (before an Exit standing last), shown, so an update never
 * hides a new feature.
 */
data class PlayerTileLayout(val order: List<PlayerTile> = PlayerTile.entries, val hidden: Set<PlayerTile> = emptySet()) {

    /** Every tile, in the viewer's order. */
    val all: List<PlayerTile>
        get() {
            val new = PlayerTile.entries - order.toSet()
            val exitLast = order.size > 1 && order.last() == PlayerTile.EXIT
            return if (exitLast) order.dropLast(1) + new + PlayerTile.EXIT else order + new
        }

    /** The tiles to draw, in order. */
    val shown: List<PlayerTile> get() = all.filter { it !in hidden }

    val isDefault: Boolean get() = all == PlayerTile.entries && hidden.isEmpty()

    fun toggled(tile: PlayerTile): PlayerTileLayout = copy(order = all, hidden = if (tile in hidden) hidden - tile else hidden + tile)

    /** [tile] one place earlier (−1) or later (+1); at an end it stays. */
    fun moved(tile: PlayerTile, step: Int): PlayerTileLayout {
        val list = all.toMutableList()
        val from = list.indexOf(tile)
        val to = (from + step).coerceIn(0, list.lastIndex)
        if (from < 0 || to == from) return this
        list.removeAt(from)
        list.add(to, tile)
        return copy(order = list)
    }

    /** [extra] tiles the layout does not name, after the viewer's own but before an Exit standing last. */
    fun <T> withExtra(tiles: List<T>, extra: List<T>): List<T> {
        if (extra.isEmpty() || tiles.isEmpty() || shown.lastOrNull() != PlayerTile.EXIT) return tiles + extra
        return tiles.dropLast(1) + extra + tiles.last()
    }

    /** "GUIDE,-HISTORY,…": the order, a hidden tile with a minus; empty for the usual layout. */
    fun encode(): String = if (isDefault) "" else all.joinToString(",") { if (it in hidden) "-${it.name}" else it.name }

    companion object {
        val DEFAULT = PlayerTileLayout()

        /** Unknown names (a newer backup, a typo) are dropped; the rest is kept. */
        fun decode(raw: String?): PlayerTileLayout {
            val parts = raw.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }
            if (parts.isEmpty()) return DEFAULT
            val order = ArrayList<PlayerTile>()
            val hidden = HashSet<PlayerTile>()
            for (p in parts) {
                val off = p.startsWith("-")
                val tile = PlayerTile.entries.firstOrNull { it.name == p.removePrefix("-") } ?: continue
                if (tile in order) continue
                order += tile
                if (off) hidden += tile
            }
            return PlayerTileLayout(order, hidden)
        }
    }
}
