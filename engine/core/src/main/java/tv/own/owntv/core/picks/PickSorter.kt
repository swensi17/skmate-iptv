package tv.own.owntv.core.picks

/** What the rows ask of one title of the playlist; [canonicalTitle] is its name without the provider's marks. */
data class PickSource(
    val id: Long,
    val categoryId: Long?,
    val name: String,
    val canonicalTitle: String,
    val parsedYear: Int?,
    val rating: Double?,
    val addedAt: Long?,
)

enum class PickKind { NOW, NEW, ADDED, BEST, GENRE }

/** One row: the ids of its titles, best first. [genre]: TMDB's name of it, for [PickKind.GENRE] alone. */
data class PickedRow(val kind: PickKind, val genre: String?, val ids: List<Long>)

/**
 * Rows of the playlist's own films by what they are: watched now, new, added lately, the best, the genres. The titles
 * are [offer]ed one by one and none is kept but those that may stand in a row, so a library of any size costs the
 * same memory. Without a [catalog] the years, the marks and the dates of the playlist give the rows they can.
 */
class PickSorter(private val catalog: FilmCatalog?, private val now: Long, private val thisYear: Int) {

    /** One film stands in a playlist in several qualities: [one] is what they share. */
    private class Pick(val id: Long, val one: Any, val year: Int, val mark: Double, val added: Long, val known: KnownFilm?)

    private class Row(private val order: Comparator<Pick>) {
        private val held = HashMap<Any, Pick>()

        fun offer(pick: Pick) {
            val was = held[pick.one]
            if (was != null && order.compare(was, pick) <= 0) return
            held[pick.one] = pick
            if (held.size > KEPT * 2) best().let { top -> held.clear(); top.forEach { held[it.one] = it } }
        }

        fun best(): List<Pick> = held.values.sortedWith(order).take(KEPT)
    }

    private val byMark = compareByDescending<Pick> { it.mark }.thenBy { it.id }
    private val week = Row(compareBy<Pick> { it.known?.place ?: Int.MAX_VALUE }.thenBy { it.id })
    private val fresh = Row(compareByDescending<Pick> { it.year }.then(byMark))
    private val added = Row(compareByDescending<Pick> { it.added }.thenBy { it.id })
    private val best = Row(byMark)
    private val genres = HashMap<Int, Row>()
    private val genreSize = HashMap<Int, Int>()
    private var all = 0
    private var lately = 0

    /** The posters TMDB has for the titles of [rows], by their ids. */
    val posters = HashMap<Long, String>()

    /** A film's poster for every folder that has one. */
    val folders = HashMap<Long, String>()

    fun offer(film: PickSource) {
        all++
        val title = film.canonicalTitle.ifBlank { film.name }
        val known = catalog?.find(title, film.parsedYear)
        known?.poster?.let { poster -> film.categoryId?.let { folders.getOrPut(it) { poster } } }
        val year = film.parsedYear ?: known?.year ?: 0
        // A provider's mark may be out of five or of a hundred: only one out of ten is believed.
        val mark = known?.mark?.takeIf { it > 0 } ?: film.rating?.takeIf { it in 0.0..TOP_MARK } ?: 0.0
        val isLate = film.addedAt != null && film.addedAt > now - ADDED_MS && film.addedAt <= now + DAY_MS
        val isNew = year in thisYear - 1..thisYear + 1
        if (isLate) lately++
        if (known == null && !isLate && !isNew && mark < BEST) return
        val one: Any = known ?: plainName(halves(title).first())
        val pick = Pick(film.id, one, year, mark, film.addedAt ?: 0, known)
        if (isNew) fresh.offer(pick)
        if (isLate) added.offer(pick)
        if (mark >= BEST) best.offer(pick)
        if (known != null) offerKnown(known, pick)
    }

    private fun offerKnown(known: KnownFilm, pick: Pick) {
        if (known.place != null) week.offer(pick)
        for (g in known.genres) {
            genres.getOrPut(g) { Row(byMark) }.offer(pick)
            genreSize[g] = (genreSize[g] ?: 0) + 1
        }
    }

    private fun idsOf(row: Row): List<Long> = row.best().map { pick ->
        pick.known?.poster?.let { posters[pick.id] = it }
        pick.id
    }

    /** The rows, the likeliest first; none for a small playlist, which is seen whole as it is. */
    fun rows(): List<PickedRow> {
        if (all < SMALL) return emptyList()
        val rows = buildList {
            add(PickedRow(PickKind.NOW, null, idsOf(week)))
            add(PickedRow(PickKind.NEW, null, idsOf(fresh)))
            // A provider that filled its whole library in one day says nothing by it.
            if (lately * 2 < all) add(PickedRow(PickKind.ADDED, null, idsOf(added)))
            add(PickedRow(PickKind.BEST, null, idsOf(best)))
            genreSize.entries.sortedWith(compareByDescending<Map.Entry<Int, Int>> { it.value }.thenBy { it.key })
                .mapNotNull { (g, _) -> catalog?.genres?.get(g)?.let { it to genres.getValue(g) } }
                .take(GENRES)
                .forEach { (name, row) ->
                    add(PickedRow(PickKind.GENRE, name.replaceFirstChar(Char::titlecase), idsOf(row)))
                }
        }
        return rows.filter { it.ids.size >= LEAST }
    }

    companion object {
        /** Fewer do not fill a row, more are not looked through sideways. */
        const val LEAST = 6
        const val MOST = 20

        /** A few more than [MOST]: some of them may be hidden by the viewer. */
        private const val KEPT = 30
        private const val GENRES = 7
        private const val SMALL = 24
        private const val BEST = 7.5
        private const val TOP_MARK = 10.0
        private const val DAY_MS = 86_400_000L
        private const val ADDED_MS = 45 * DAY_MS
    }
}
