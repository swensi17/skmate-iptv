package tv.own.owntv.core.kino

enum class KinoOrder { KNOWN, NEW, OLD, BEST, AZ }
/** The films marked as favourites, among the categories of [KinoPick.folder]. */
const val KINO_FAVOURITES = "\u2665"

enum class KinoType {
    ALL, MOVIES, SERIES, TOONS,

    /** Of the channels of YouTube. */
    CLIPS,
}

/** What the filters are set to; [from] is one of [KinoPlaces] or the number of a playlist, [folder] a category of one. */
data class KinoPick(
    val type: KinoType = KinoType.ALL,
    val genre: String? = null,
    val decade: Int? = null,
    val country: String? = null,
    val studio: String? = null,
    val set: String? = null,
    /** A channel opened whole ([KinoTube]): the other filters are not for its clips. */
    val tube: String? = null,
    val from: String? = null,
    val folder: String? = null,
    val order: KinoOrder = KinoOrder.KNOWN,
) {
    val isPicked: Boolean get() = this != None

    /** Inside a studio, a collection or a channel, opened from its card. */
    val isInside: Boolean get() = studio != null || set != null || tube != null

    fun takes(it: KinoItem, isMarked: Boolean = false): Boolean = takesFolder(it, isMarked) &&
        takesType(it) &&
        (genre == null || genre in it.genres) &&
        (decade == null || decadeOf(it.year) == decade) &&
        (country == null || country in it.countries) &&
        (studio == null || studio in it.studios) &&
        (set == null || set in it.sets) &&
        (from == null || it.from == from)

    private fun takesFolder(it: KinoItem, isMarked: Boolean): Boolean = when (folder) {
        null -> !it.isAdult
        KINO_FAVOURITES -> isMarked
        else -> it.folder == folder
    }

    private fun takesType(it: KinoItem): Boolean = when (type) {
        KinoType.ALL -> true
        KinoType.TOONS -> it.isToon
        KinoType.MOVIES -> !it.isToon && !it.isSeries && !it.isClip
        KinoType.SERIES -> !it.isToon && it.isSeries
        KinoType.CLIPS -> it.isClip
    }

    companion object {
        val None = KinoPick()
    }
}

private const val YEARS_IN_DECADE = 10
private const val USUAL_CHOICE = 3

fun decadeOf(year: Int): Int = year / YEARS_IN_DECADE * YEARS_IN_DECADE

/** A name as it is searched and put in order: "Ёлки" stands and is found as "елки". */
fun foldName(name: String): String = name.lowercase().replace('ё', 'е')

fun ordered(items: List<KinoItem>, order: KinoOrder): List<KinoItem> = when (order) {
    KinoOrder.KNOWN -> items.sortedByDescending { it.worth }
    KinoOrder.NEW -> items.sortedByDescending { it.year }
    KinoOrder.OLD -> items.sortedBy { it.year }
    KinoOrder.BEST -> items.sortedWith(compareByDescending<KinoItem> { it.mark ?: 0.0 }.thenByDescending { it.votes })
    KinoOrder.AZ -> items.map { foldName(it.name) to it }.sortedBy { it.first }.map { it.second }
}

/** The films [pick] takes whose name has [query] in it. */
fun picked(
    items: List<KinoItem>,
    pick: KinoPick,
    query: String = "",
    isMarked: (KinoItem) -> Boolean = { false },
): List<KinoItem> {
    return ordered(named(items.filter { pick.takes(it, isMarked(it)) }, query), pick.order)
}

/** Those of [items] whose name has [query] in it, in their own order. */
fun named(items: List<KinoItem>, query: String): List<KinoItem> {
    val asked = foldName(query.trim())
    return if (asked.isEmpty()) items else items.filter { asked in foldName(it.name) }
}

/** The values a filter offers, the most common first; a value of one or two films is no choice. */
fun <T> choices(items: List<KinoItem>, least: Int = USUAL_CHOICE, of: (KinoItem) -> List<T>): List<T> {
    val count = LinkedHashMap<T, Int>()
    for (item in items) for (value in of(item)) count[value] = (count[value] ?: 0) + 1
    return count.entries.filter { it.value >= least }.sortedByDescending { it.value }.map { it.key }
}
