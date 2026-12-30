package tv.own.owntv.core.kino

import java.util.Calendar

enum class KinoLook { POSTER, WIDE, TOP, BIG, STUDIO, TILE, FAN }

/** The rows by what is in them, in the order they are made; the words for them are in the resources. */
enum class KinoRowId {
    TOP, ADDED, STUDIOS, HOLIDAY, NOW, LATEST, COMEDY, KIDS, KIDSETS, SETS, HOME, LOVE, CRIME, SHOWS, SAGAS, WAR, MAGIC, LANDS,
    ADVENTURE, FANTASY, ABROAD, PEOPLE, SERIES, WORLD, PARTS, DRAMA, TOONS,

    /** A category of the viewer's playlists. */
    FILED, FRESH, REST,

    /** The newest clips of a YouTube channel. */
    TUBE,

    /** What the viewer marked; it stands over the others and is not made with them. */
    FAVOURITES,
}

sealed interface KinoRow {
    val id: KinoRowId
    val look: KinoLook

    /** One of its own for every row of the page. */
    val key: String get() = id.name

    /** The name the author gave it; null: it goes by its [id]. */
    val title: String?

    /** What the author knows it by. */
    val planId: String get() = id.name.lowercase()

    fun named(title: String): KinoRow
}

class KinoFilms(
    override val id: KinoRowId,
    override val look: KinoLook,
    val items: List<KinoItem>,
    /** The category the row is named by. */
    val folder: String? = null,
    /** The channel or the category of the author the row is of, or that something was added to it from. */
    val tube: KinoTube? = null,
    override val title: String? = null,
) : KinoRow {
    private val own: String? get() = folder ?: tube?.id?.takeIf { id == KinoRowId.TUBE }
    override val key: String get() = own?.let { "${id.name}|$it" } ?: id.name
    override val planId: String get() = own ?: super.planId
    override fun named(title: String) = KinoFilms(id, look, items, folder, tube, title)

    /** The category holds more than the row shows. */
    val hasMore: Boolean by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val chosen = tube?.films.orEmpty().mapTo(HashSet()) { it.key }
        tube != null && tube.size > items.count { it.isClip || it.key in chosen }
    }
}

class KinoTiles(
    override val id: KinoRowId,
    override val look: KinoLook,
    val tiles: List<KinoTile>,
    override val title: String? = null,
) : KinoRow {
    override fun named(title: String) = KinoTiles(id, look, tiles, title)
}

/** A studio by its mark, or a collection by a still or by the posters of its three best films ([fan]). */
class KinoTile(
    val id: String,
    val name: String,
    val isStudio: Boolean,
    val pic: String?,
    val fan: List<String> = emptyList(),
    val count: Int = 0,
    val shows: Int = 0,
)

/** The rows of the first page. A film stands in one row only. */
fun kinoRows(items: List<KinoItem>, hall: KinoHall, now: Calendar = Calendar.getInstance()): List<KinoRow> =
    KinoRowMaker(items, hall, now).made()

private class KinoRowMaker(items: List<KinoItem>, private val hall: KinoHall, private val now: Calendar) {
    private class Had {
        var films = 0
        var shows = 0
        var toons = 0
        var magic = 0
        var heat = 0
        var best: KinoItem? = null
        val fan = ArrayList<String>()
        val kids = ArrayList<String>()
    }

    /** What the author added to a row of ours; everything else of his is a row of its own. */
    private val shelves = hall.tubes.filter { it.id in Ours }.associateBy { it.id }
    private val tubes = hall.tubes.filter { it.id !in Ours }.map {
        KinoFilms(KinoRowId.TUBE, if (it.clips.isEmpty()) KinoLook.POSTER else KinoLook.WIDE, it.first(), tube = it)
    }

    /** What the author put into a category stands there and in no other row of films. */
    private val chosen = HashMap<String, String>().apply {
        for (tube in hall.tubes) for (film in tube.films) putIfAbsent(film.twin, tube.id)
    }
    private val inTubes = hall.tubes.flatMapTo(HashSet()) { tube -> tube.clips.flatMap { it.links } }

    /**
     * Added by hand, the newest first: one no list of films knows would otherwise stand last. A clip that stands in the
     * row of its channel is not shown twice.
     */
    private val added = items.filter { it.isMine && !it.isAdult && it.links.none(inTubes::contains) }.take(MOST)
    private val all = ordered(items.filter { !it.isAdult }, KinoOrder.KNOWN)
    private val used = HashSet<String>()
    private val rows = ArrayList<KinoRow>()
    private val count = counted()

    /** Stills shown by a collection, posters standing in front, collections that have a row. */
    private val shown = HashSet<String>()
    private val front = HashSet<String>()
    private val stands = HashSet<String>()

    private fun counted(): Map<String, Had> {
        val out = HashMap<String, Had>()
        val seen = HashSet<String>()
        for (item in all) {
            if (!seen.add(item.twin)) continue
            val forKids = item.isToon || "семейный" in item.genres
            val magic = "фэнтези" in item.genres
            for (id in item.studios + item.sets) {
                val had = out.getOrPut(id, ::Had)
                had.films++
                if (item.isSeries) had.shows++
                if (forKids) had.toons++
                if (magic) had.magic++
                if (had.films <= HOTTEST) had.heat += item.heat
                if (had.best == null && item.hasStill) had.best = item
                val poster = item.poster ?: continue
                if (had.fan.size < FAN * 4) had.fan += poster
                if (forKids && had.kids.size < FAN * 4) had.kids += poster
            }
        }
        return out
    }

    private fun films(id: String) = count[id]?.films ?: 0

    private fun KinoTube.first(): List<KinoItem> = (films + clips).distinctBy { it.key }.take(MOST)

    /** What the author added stands first; with his clips among them the pictures lie. */
    private fun add(id: KinoRowId, look: KinoLook, list: List<KinoItem>, most: Int = MOST, folder: String? = null) {
        val name = id.name.lowercase()
        val shelf = shelves[name]
        val looks = if (shelf?.clips.isNullOrEmpty()) look else KinoLook.WIDE
        val own = ArrayList(shelf?.first().orEmpty())
        val here = own.mapTo(HashSet()) { it.twin }
        val onStill = looks == KinoLook.WIDE || looks == KinoLook.BIG
        for (item in list) {
            if (own.size >= most) break
            val isFree = item.twin !in used && (chosen[item.twin] ?: name) == name
            if (isFree && (!onStill || item.hasStill) && here.add(item.twin)) own += item
        }
        if (own.size < LEAST && shelf == null) return
        used += here
        rows += KinoFilms(id, looks, own, folder, shelf)
    }

    /** The ten most watched, just as the server counted them; false: it knows too few. */
    private fun watched(): Boolean {
        val top = hall.top.take(TEN)
        if (top.size < LEAST_TOP) return false
        used += top.map { it.twin }
        rows += KinoFilms(KinoRowId.TOP, KinoLook.TOP, top, tube = shelves[KinoRowId.TOP.name.lowercase()])
        return true
    }

    /** The rows as the author set them. A row he has no word on stays after the one it stood after. */
    private fun placed(plan: KinoPlan): List<KinoRow> {
        val order = plan.order.withIndex().associate { (at, id) -> id to at }
        var last = -1
        val places = rows.map { row ->
            val own = order[row.planId]
            if (own != null && row.id != KinoRowId.TUBE) last = own
            row to (own ?: last)
        }
        return places.filter { (row) -> row.planId !in plan.hidden }.sortedBy { it.second }
            .map { (row) -> plan.names[row.planId]?.let(row::named) ?: row }
    }

    /** What no list of films knows stands as the provider filed it. */
    private fun filed() {
        val folders = LinkedHashMap<String, MutableList<KinoItem>>()
        for (item in all) if (item.votes == 0 && item.folder != null) folders.getOrPut(item.folder) { ArrayList() } += item
        folders.entries.sortedByDescending { it.value.size }.take(FOLDERS)
            .forEach { (name, films) -> add(KinoRowId.FILED, KinoLook.POSTER, films, folder = name) }
    }

    private fun tiles(id: KinoRowId, look: KinoLook, list: List<KinoTile>, least: Int) {
        if (list.size >= least) rows += KinoTiles(id, look, list.take(TILES))
    }

    /** Three posters of one collection: the film in front has not stood in front of another. */
    private fun three(id: String, isForKids: Boolean): List<String> {
        val had = count[id]
        val own = had?.kids?.takeIf { isForKids && it.size >= FAN } ?: had?.fan.orEmpty()
        val first = own.firstOrNull { it !in front } ?: own.firstOrNull() ?: return own
        front += first
        return (listOf(first) + (own - first)).take(FAN)
    }

    /** Collections as posters over posters; one stands in one row only, the most looked for first. */
    private fun fans(id: KinoRowId, list: List<KinoTile>, least: Int, most: Int = MOST) {
        val own = list.filter { it.id !in stands && films(it.id) >= least && (count[it.id]?.fan?.size ?: 0) >= FAN }
            .sortedWith(compareByDescending<KinoTile> { count[it.id]?.heat ?: 0 }.thenByDescending { films(it.id) })
            .take(most)
        if (own.size < 2) return
        stands += own.map { it.id }
        val made = own.map {
            KinoTile(it.id, it.name, it.isStudio, null, three(it.id, id == KinoRowId.KIDSETS), films(it.id), count[it.id]?.shows ?: 0)
        }
        tiles(id, KinoLook.FAN, made, least = 2)
    }

    private fun studios(group: String) = hall.studios.filter { it.group == group }.map { KinoTile(it.id, it.name, true, it.pic) }
    private fun looks(vararg looks: String) = hall.sets.filter { it.look in looks }.map { KinoTile(it.id, it.name, false, null) }
    private fun List<KinoTile>.mostly(of: (Had) -> Int) =
        filter { set -> count[set.id]?.let { of(it) >= SHARE * it.films } == true }

    /** Collections by a still of their best film; a film is the picture of one collection only. */
    private fun sets(id: KinoRowId, least: Int, vararg looks: String) {
        val own = looks(*looks).filter { films(it.id) >= least }.sortedByDescending { films(it.id) }.mapNotNull { set ->
            val best = all.firstOrNull { it.hasStill && set.id in it.sets && it.still() !in shown } ?: count[set.id]?.best
            val still = best?.still() ?: return@mapNotNull null
            shown += still
            KinoTile(set.id, set.name, false, still)
        }
        tiles(id, KinoLook.TILE, own, least = 4)
    }

    /** From the middle of December to the middle of January. */
    private fun isHoliday(): Boolean {
        val day = now.get(Calendar.DAY_OF_MONTH)
        val month = now.get(Calendar.MONTH)
        return (month == Calendar.DECEMBER && day > 10) || (month == Calendar.JANUARY && day < 15)
    }

    @Suppress("LongMethod")
    fun made(): List<KinoRow> {
        val adult = all.filter { !it.isToon }
        val main = adult.filter { it.from != KINO_WORLD }
        val newest = ordered(main, KinoOrder.NEW)
        fun of(vararg genres: String) = main.filter { item -> genres.any { it in item.genres } }

        // Not known what is watched: what is looked for this week, of what is liked, else the order of the liked.
        if (!watched()) {
            add(KinoRowId.TOP, KinoLook.TOP, main.filter { !it.isSeries && (it.mark ?: 0.0) >= LIKED }.sortedByDescending { it.heat }, TEN)
        }
        rows += tubes.take(1)
        if (added.isNotEmpty()) rows += KinoFilms(KinoRowId.ADDED, KinoLook.POSTER, added)
        val marks = hall.studios.filter { films(it.id) >= 2 }.sortedByDescending { films(it.id) }
        tiles(KinoRowId.STUDIOS, KinoLook.STUDIO, marks.map { KinoTile(it.id, it.name, true, it.pic) }, least = 3)
        val start = rows.size
        if (isHoliday()) {
            // A snowy evening in the plot does not make a dark film a New Year one.
            val snowy = all.filter { item -> NEW_YEAR in item.sets && Dark.none { it in item.genres } && Warm.any { it in item.genres } }
            add(KinoRowId.HOLIDAY, KinoLook.BIG, snowy, 12)
        }
        fans(KinoRowId.NOW, looks("now"), 3)
        add(KinoRowId.LATEST, KinoLook.POSTER, newest.filter { it.year >= now.get(Calendar.YEAR) - 1 && it.votes > 0 })
        add(KinoRowId.COMEDY, KinoLook.POSTER, of("комедия"))
        add(KinoRowId.KIDS, KinoLook.BIG, all.filter { it.from != KINO_WORLD && ("семейный" in it.genres || it.isToon) }, 14)
        fans(KinoRowId.KIDSETS, studios("kid") + looks("set", "universe").mostly { it.toons }, 3)
        sets(KinoRowId.SETS, 4, "theme", "era")
        fans(KinoRowId.HOME, studios("ru"), 3)
        add(KinoRowId.LOVE, KinoLook.POSTER, of("мелодрама"))
        add(KinoRowId.CRIME, KinoLook.POSTER, of("детектив", "криминал"))
        fans(KinoRowId.SHOWS, looks("show"), 4, 24)
        fans(KinoRowId.SAGAS, looks("universe"), 3)
        add(KinoRowId.WAR, KinoLook.WIDE, of("военный"))
        fans(KinoRowId.MAGIC, looks("set", "universe").mostly { it.magic }, 3)
        sets(KinoRowId.LANDS, 4, "land")
        add(KinoRowId.ADVENTURE, KinoLook.POSTER, of("приключения", "боевик"))
        add(KinoRowId.FANTASY, KinoLook.POSTER, of("фантастика", "фэнтези"))
        fans(KinoRowId.ABROAD, studios(""), 4)
        sets(KinoRowId.PEOPLE, 3, "person")
        add(KinoRowId.SERIES, KinoLook.POSTER, adult.filter { it.isSeries })
        add(KinoRowId.WORLD, KinoLook.WIDE, all.filter { it.from == KINO_WORLD })
        fans(KinoRowId.PARTS, looks("set"), 3, TILES)
        add(KinoRowId.DRAMA, KinoLook.POSTER, of("драма"))
        add(KinoRowId.TOONS, KinoLook.POSTER, all.filter { it.isToon })
        filed()
        add(KinoRowId.FRESH, KinoLook.POSTER, newest.filter { it.year >= FRESH_FROM && !it.isMine })
        add(KinoRowId.REST, KinoLook.POSTER, all.filter { it.votes == 0 && !it.isMine })
        // The first channel is what most come for; the others stand one by one between the rows of films.
        tubes.drop(1).forEachIndexed { i, tube -> rows.add((start + i * 2).coerceAtMost(rows.size), tube) }
        return hall.plan?.let(::placed) ?: rows
    }

    private companion object {
        const val LEAST = 6
        const val MOST = 20
        const val TILES = 40
        const val FOLDERS = 12
        const val FAN = 3
        const val TEN = 10
        const val LEAST_TOP = 4
        const val HOTTEST = 5
        const val LIKED = 6.5
        const val SHARE = 0.6
        const val FRESH_FROM = 2015
        const val NEW_YEAR = "k-new"
        val Ours = KinoRowId.entries.mapTo(HashSet()) { it.name.lowercase() }
        val Dark = listOf("ужасы", "криминал", "военный", "триллер", "история")
        val Warm = listOf("комедия", "семейный", "мультфильм", "фэнтези", "мелодрама")
    }
}
