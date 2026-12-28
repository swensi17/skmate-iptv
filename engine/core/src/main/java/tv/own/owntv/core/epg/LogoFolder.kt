package tv.own.owntv.core.epg

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A picture in the folder of logos: its file name without the ending, and the address it is shown from. */
data class FolderLogo(val name: String, val address: String)

/**
 * The viewer's folder of logos, read once: only the names are held, a picture is opened when a row shows it.
 *
 * A channel takes the file called the same, compared as the guide matcher compares names: "НТВ HD" takes "нтв.png",
 * the quality, the case, spaces and signs do not count.
 */
class LogoFolder(val place: String, logos: List<FolderLogo>) {

    /** The shortest name first: of "НТВ" and "НТВ UHD" a channel called neither takes the plain one. */
    val logos: List<FolderLogo> = logos.sortedWith(compareBy({ it.name.length }, { it.name }))

    private val exact = HashMap<String, FolderLogo>(logos.size * 2)
    private val alike = HashMap<String, MutableList<FolderLogo>>(logos.size * 2)

    /** What was found for a name: a row asks every time it is drawn. */
    private val found = ConcurrentHashMap<String, String>()

    init {
        for (logo in this.logos) {
            exact.putIfAbsent(GuideCandidates.exactKey(logo.name), logo)
            alike.getOrPut(likeness(logo.name)) { ArrayList(1) }.add(logo)
        }
    }

    val isEmpty: Boolean get() = logos.isEmpty()

    /** The address of the logo that goes to a channel called [name]. */
    fun find(name: String): String? {
        if (isEmpty || name.isBlank()) return null
        if (found.size > MAX_FOUND) found.clear()
        return found.getOrPut(name) { search(name)?.address.orEmpty() }.ifEmpty { null }
    }

    private fun search(name: String): FolderLogo? {
        exact[GuideCandidates.exactKey(name)]?.let { return it }
        val same = alike[likeness(name)] ?: return null
        val shift = EpgMatcher.tzShift(name)
        // "НТВ +2" takes its own file, then the plain one.
        return same.firstOrNull { EpgMatcher.tzShift(it.name) == shift }
            ?: same.firstOrNull { EpgMatcher.tzShift(it.name) == 0 }
            ?: same.first()
    }

    private val candidates by lazy {
        this.logos.map { GuideCandidate(it.address, it.name, hasProgrammes = true, normName = normal(it.name)) }
    }

    /** The logos as the "Match EPG" window lists guide channels: those like any of [names] first, then all of them. */
    suspend fun pick(names: List<String>, query: String): GuidePick = withContext(Dispatchers.Default) {
        val asked = candidates.filter { query.isBlank() || EpgMatcher.matchesNormalizedSearch(query, it.normName, "") }
        GuidePickOrder.of(names, asked, whole = query.isBlank())
    }

    companion object {
        val NONE = LogoFolder("", emptyList())

        /** The pictures a logo can be. */
        val PICTURES = setOf("png", "jpg", "jpeg", "webp", "bmp", "gif")

        private const val MAX_FOUND = 8192

        /** Names shorter than this keep their spaces: "1 1" is not "11". */
        private const val TIGHT_FROM = 4

        fun isPicture(file: String): Boolean = !file.startsWith(".") && file.substringAfterLast('.', "").lowercase() in PICTURES

        /** Nothing is left of a channel called "HD" by the matcher: such a name stands as written. */
        private fun normal(name: String): String = EpgMatcher.normalizeForEpg(name).ifEmpty { GuideCandidates.exactKey(name) }

        private fun likeness(name: String): String {
            val normal = normal(name)
            val tight = normal.replace(" ", "")
            return if (tight.length >= TIGHT_FROM) tight else normal
        }
    }
}
