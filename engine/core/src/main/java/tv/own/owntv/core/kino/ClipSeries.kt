package tv.own.owntv.core.kino

/** A video by its whole title; songs go one after another, whoever sings. */
class ClipName(val text: String, val isSong: Boolean = false)

/** What a video is to the one beside it. */
enum class ClipLink { EPISODE, PART, SHOW, LIST }

/** The place [at] in the list, and what stands there. */
data class ClipBeside(val at: Int, val link: ClipLink)

/**
 * What is logical to play after a video of a channel: the next episode or part, then the next video of the same show,
 * then the next of the [list]. The channels only have titles ("Следопыт | 2 сезон | 30 серия | Везунчик"), so it is
 * read from them.
 */
class ClipSeries(private val list: List<ClipName>) {
    /** The shows by the piece of a title they are named in, by their stems. */
    private val shows: Set<String> by lazy(LazyThreadSafetyMode.NONE) {
        val count = LinkedHashMap<String, Int>()
        for (clip in list) {
            pieces(clip.text).map { stemsOf(it).joinToString(" ") }.filter { it.length > 2 }.distinct()
                .forEach { count[it] = (count[it] ?: 0) + 1 }
        }
        // Said in half of all titles it is the channel itself; said twice it is a chance.
        count.filter { (show, n) -> n >= (if (' ' in show) PHRASE else WORD) && n * 2 <= list.size }.keys
    }

    /** The stems of a title, read once: a channel has thousands of them, and every show is looked for in all. */
    private val stems = arrayOfNulls<String>(list.size)

    private fun stemsAt(at: Int): String =
        stems[at] ?: stemsOf(list[at].text).joinToString(" ").also { stems[at] = it }

    /** The shows a video may be of, the one that says most about it first. */
    private fun showsOf(at: Int): List<String> {
        val all = stemsAt(at)
        return shows.filter { holds(all, it) }.sortedByDescending { it.length }
    }

    /** What goes after ([step] 1) or before (-1) the video [at]; null: nothing does. */
    fun beside(at: Int, step: Int): ClipBeside? {
        val me = list.getOrNull(at) ?: return null
        val way = if (step > 0) at + 1..list.lastIndex else at - 1 downTo 0
        if (me.isSong) return way.firstOrNull()?.let { ClipBeside(it, ClipLink.LIST) }
        val side = Side(me.text, clipNumber(me.text), showsOf(at), step)
        side.number?.let { number ->
            numbered(at, side, number)?.let {
                return ClipBeside(it, if (number.kind == ClipNumber.Kind.PART) ClipLink.PART else ClipLink.EPISODE)
            }
        }
        for (show in side.shows) {
            way.firstOrNull { holds(stemsAt(it), show) && side.fits(list[it].text) }
                ?.let { return ClipBeside(it, ClipLink.SHOW) }
        }
        return way.firstOrNull { side.fits(list[it].text) }?.let { ClipBeside(it, ClipLink.LIST) }
    }

    /** The video with the next number, wherever it stands. */
    private fun numbered(at: Int, side: Side, number: ClipNumber): Int? {
        var best: Int? = null
        var most = 0.0
        val want = (if (side.step > 0) number.to + 1 else number.from - 1).toString()
        val mayBegin = number.season != null && side.step > 0
        list.forEachIndexed { i, clip ->
            // Most titles are left without reading them whole: old TVs are slow.
            val isLikely = i != at && (want in clip.text || (mayBegin && "1" in clip.text))
            if (!isLikely || side.isAd(clip.text)) return@forEachIndexed
            val good = clipNumber(clip.text)?.let { side.worth(number, it) } ?: 0.0
            if (good > most) {
                most = good
                best = i
            }
        }
        return best
    }

    /** A video and the way from it: [step] is 1 to the next one and -1 back. */
    private class Side(private val text: String, val number: ClipNumber?, val shows: List<String>, val step: Int) {
        fun isAd(other: String) = Ad.containsMatchIn(other) && !Ad.containsMatchIn(text)

        fun fits(other: String) = !isAd(other) && !isWrong(other)

        /** Of the same series but on the wrong side: seen already, or not yet. */
        private fun isWrong(other: String): Boolean {
            val mine = number ?: return false
            val its = clipNumber(other)?.takeIf { oneRow(mine, it) > 0 } ?: return false
            val seasons = (its.season ?: 0) - (mine.season ?: 0)
            val by = if (seasons != 0) seasons else its.from - mine.from
            return by * step <= 0
        }

        /** How sure it is that [other] goes right beside: here, or as the first episode of the next season. */
        fun worth(mine: ClipNumber, other: ClipNumber): Double {
            val isNear = if (step > 0) other.from == mine.to + 1 else other.to == mine.from - 1
            val isHere = other.season == mine.season && isNear
            val isOver = step > 0 && mine.season != null && other.season == mine.season + 1 && other.from == 1
            val row = if (isHere || isOver) oneRow(mine, other) else 0.0
            return if (row > 0 && isHere) row + HERE else row
        }

        /** Two numbered videos of one series, or two parts of one whole; 0: they are not. */
        private fun oneRow(mine: ClipNumber, other: ClipNumber): Double {
            if (mine.kind != other.kind) return 0.0
            val same = alike(mine.base, other.base)
            val isShow = shows.any { holds(other.base.joinToString(" "), it) }
            // A series is told by its name, a part of something by the whole of its title.
            val isOne = same >= ALIKE || (mine.near.isNotEmpty() && mine.near == other.near) ||
                (mine.kind == ClipNumber.Kind.EPISODE && isShow)
            return if (isOne) 1 + same + (if (isShow) 1 else 0) else 0.0
        }
    }

    private companion object {
        /** In how many titles a show of one word, or of several, is named. */
        const val WORD = 8
        const val PHRASE = 4
        const val HERE = 3
        const val ALIKE = 0.6
        val Ad = Regex("трейлер|тизер|анонс|teaser|trailer", RegexOption.IGNORE_CASE)

        fun holds(stems: String, show: String) = " $show " in " $stems "

        fun alike(one: List<String>, other: List<String>): Double {
            val a = one.toSet()
            val b = other.toSet()
            if (a.isEmpty() && b.isEmpty()) return 1.0
            val both = a.count { it in b }
            return both.toDouble() / (a.size + b.size - both)
        }
    }
}

/** Which video of a series it is: an episode, a part or just a number, [from] and [to] when there are several in one. */
class ClipNumber(
    val kind: Kind,
    val from: Int,
    val to: Int,
    val season: Int?,
    /** The title without its numbers. */
    internal val base: List<String>,
    /** The piece the number stood after. */
    internal val near: String,
) {
    enum class Kind { EPISODE, PART, NUMBER }
}

private val FromTo = Regex(
    """с\s*(\d{1,4})\s*по\s*(\d{1,4})\s*сери|(\d{1,4})\s*[-–—]\s*(\d{1,4})\s*сери|сери[ияй]\s*(\d{1,4})\s*[-–—]\s*(\d{1,4})""",
)
private val Episode = Regex(
    """s\d{1,2}\s*e(\d{1,4})|(\d{1,4})\s*(?:-?[а-я]{1,2}\s+)?(?:серия|выпуск|эпизод)(?![а-я])|""" +
        """(?:серия|выпуск|эпизод|episode|ep\.?)\s*[#№]?\s*(\d{1,4})""",
)
private val Part = Regex(
    """(?:часть|ч\.|part)\s*[#№]?\s*(\d{1,3})(?!\d)|(\d{1,3})\s*(?:-?[а-я]{1,2}\s+)?часть(?![а-я])""",
)
private val Mark = Regex("""[#№]\s*(\d{1,4})(?!\d)""")
private val Season = Regex(
    """s(\d{1,2})\s*e\d|(\d{1,2})\s*(?:-?[а-я]{1,2}\s+)?сезон(?!ов)|(?:сезон|season)\s*(\d{1,2})(?!\d)""",
)

/** Words that say what kind of video it is, not which show. */
private val Plain = Regex(
    """(?:лучш|документаль|года|году|сери|сборн|минут|част|сезон|подряд|новы|нова|ново|премьер|коллекц|мульт|детей|детям|""" +
        """трейлер|выпуск|эпизод|фильм|самы|полн|официальн|смотр|момент|канал|смешн|короткометраж|episod|season|lyric|video|""" +
        """official|nickelodeon|cyrillic|союзмультфильм|youtube).*|""" +
        """мин|час|часа|часов|дет|все|топ|hd|скоро|уже|про|для|на|из|и|с|со|в|во|не|по|от|до|к|у|о|об|за|это|как|что|кто|или|""" +
        """the|a|of|best|full|new|part|and|in|to|tv""",
)
private val Word = Regex("""[a-zа-я][a-zа-я0-9]*|\d+[a-zа-я]+""")
private val Letters = Regex("""[a-zа-я]{2}""")

/** A line, a dash, a colon, a mark or a picture stands between the pieces of a title. */
private val Between = Regex("""[^0-9a-zа-я\s'’.,()\-]+|\s-\s|\.\s|\(|\)""")

private fun pieces(text: String): List<String> = plain(text).split(Between).map { it.trim() }.filter { it.isNotEmpty() }

private fun stemsOf(text: String): List<String> =
    Word.findAll(plain(text)).map { it.value }.filterNot(Plain::matches).map(::stem).toList()

private fun numbers(found: MatchResult): List<Int> = found.groupValues.drop(1).filter { it.isNotEmpty() }.map { it.toInt() }

/** The number a title says; null: it has none. */
fun clipNumber(name: String): ClipNumber? {
    val text = plain(name)
    val season = Season.find(text)
    val (kind, found) = (FromTo.find(text) ?: Episode.find(text))?.let { ClipNumber.Kind.EPISODE to it }
        ?: Part.find(text)?.let { ClipNumber.Kind.PART to it }
        ?: Mark.find(text)?.let { ClipNumber.Kind.NUMBER to it } ?: return null
    val all = numbers(found)
    val said = pieces(text.substring(0, found.range.first))
        .lastOrNull { Letters.containsMatchIn(it) && !Season.containsMatchIn(it) }.orEmpty()
    // "48 часов" is a name too, though every word of it is a plain one.
    val near = stemsOf(said).joinToString(" ").ifEmpty { if (kind == ClipNumber.Kind.EPISODE) said else "" }
    val rest = text.replaceFirst(found.value, " ").let { if (season == null) it else it.replaceFirst(season.value, " ") }
    return ClipNumber(kind, all.first(), all.last(), season?.let { numbers(it).first() }, stemsOf(rest), near)
}
