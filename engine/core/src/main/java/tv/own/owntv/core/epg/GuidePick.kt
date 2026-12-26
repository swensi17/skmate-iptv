package tv.own.owntv.core.epg

import java.text.Normalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * What the "Match EPG" list offers for one channel: the guide channels that resemble it, best first, then every
 * guide channel in alphabetical order with the place each letter begins at.
 */
data class GuidePick(
    val similar: List<GuideCandidate> = emptyList(),
    val others: List<GuideCandidate> = emptyList(),
    val letters: List<Letter> = emptyList(),
    /** The place in [letters] the channel's own name begins with. */
    val ownLetter: Int = 0,
) {
    /** A letter and the place in [others] of the first name that begins with it. */
    data class Letter(val text: String, val at: Int)

    val isEmpty: Boolean get() = similar.isEmpty() && others.isEmpty()
}

/**
 * Puts the "Match EPG" list in order. Ordering only: nothing here links a channel, and the automatic matcher
 * ([EpgMatcher.bestEpgMatch]) keeps its own, much stricter bounds.
 */
object GuidePickOrder {

    /** From this score on a guide channel is taken for a similar one. */
    private const val SIMILAR = 0.55

    /** When none is that close, the nearest are offered all the same, down to this score. */
    private const val FAINT = 0.3
    private const val MAX_SIMILAR = 20

    /** A guide channel with no programmes is worth showing on top only when the name is nearly the same. */
    private const val MAX_EMPTY = 5

    /** "Россия 1" and "Rossiya 1": the same name in the other alphabet, a hair below the same spelling. */
    private const val OTHER_ALPHABET = 0.98
    private const val OTHER_SHIFT = 0.03
    private const val PARALLEL_FROM = 400
    private const val DIGITS = "#"

    /** Every name a channel is known by here: its own from the playlist and the one the viewer gave it. */
    private class Target(raw: String) {
        val name = EpgMatcher.normalizeForEpg(raw)
        val digits = EpgMatcher.digitRuns(name)
        val tokens = EpgMatcher.tokens(name)
        val latin = latin(name)
        val latinTokens = EpgMatcher.tokens(latin)
        val shift = EpgMatcher.tzShift(raw)
    }

    /**
     * [items] for a channel called any of [names]. [whole] is the list as it opens: every channel under its letter,
     * the similar ones included. A search result lists each channel once.
     */
    suspend fun of(names: List<String>, items: List<GuideCandidate>, whole: Boolean): GuidePick {
        val targets = names.filter { it.isNotBlank() }.distinct().map(::Target).filter { it.name.isNotEmpty() }
        val similar = if (targets.isEmpty()) emptyList() else similar(items, scores(targets, items))
        val taken = if (whole) emptySet() else similar.mapTo(HashSet()) { it.epgChannelId }
        val keyed = items.filter { it.epgChannelId !in taken }.map { key(it.displayName ?: it.epgChannelId) to it }
            .sortedBy { it.first }
        val letters = letters(keyed.map { it.first })
        val own = targets.map { letter(it.name) } + similar.map { letter(key(it.displayName ?: it.epgChannelId)) }
        return GuidePick(
            similar = similar,
            others = keyed.map { it.second },
            letters = letters,
            ownLetter = own.firstNotNullOfOrNull { l -> letters.indexOfFirst { it.text == l }.takeIf { it >= 0 } } ?: 0,
        )
    }

    private suspend fun scores(targets: List<Target>, items: List<GuideCandidate>): List<Double> {
        fun of(item: GuideCandidate) = targets.maxOf { score(it, item) }
        if (items.size < PARALLEL_FROM) return items.map(::of)
        val workers = maxOf(2, Runtime.getRuntime().availableProcessors())
        return coroutineScope {
            items.chunked((items.size + workers - 1) / workers)
                .map { part -> async(Dispatchers.Default) { part.map(::of) } }
                .awaitAll().flatten()
        }
    }

    /** The best of the four ways to compare: by name and by id, as written and with both in Latin letters. */
    private fun score(target: Target, item: GuideCandidate): Double {
        var best = 0.0
        for (name in arrayOf(item.normName, item.normId)) {
            if (name.isEmpty()) continue
            val digits = EpgMatcher.digitRuns(name)
            best = maxOf(
                best,
                EpgMatcher.scoreNormalized(target.name, name, target.digits, digits, target.tokens, EpgMatcher.tokens(name)),
            )
            val latin = latin(name)
            if (latin == name && target.latin == target.name) continue
            val other = EpgMatcher.tokens(latin)
            best = maxOf(
                best,
                OTHER_ALPHABET *
                    EpgMatcher.scoreNormalized(target.latin, latin, target.digits, digits, target.latinTokens, other),
            )
        }
        val shifted = EpgMatcher.tzShift(item.displayName ?: item.epgChannelId) != target.shift
        return if (shifted) best - OTHER_SHIFT else best
    }

    /** The nearest names, those with programmes before the empty ones. */
    private fun similar(items: List<GuideCandidate>, scores: List<Double>): List<GuideCandidate> {
        val ranked = items.indices.filter { scores[it] >= FAINT }.sortedByDescending { scores[it] }
        val (full, empty) = ranked.partition { items[it].hasProgrammes }
        val close = full.filter { scores[it] >= SIMILAR }.ifEmpty { full }.take(MAX_SIMILAR)
        val named = empty.filter { scores[it] >= EpgMatcher.REVIEW_THRESHOLD }.take(MAX_EMPTY)
        return (close + named).ifEmpty { empty.take(MAX_SIMILAR) }.map(items::get)
    }

    /** The name as the alphabet reads it: from its first letter or digit, capitals and accents evened out. */
    internal fun key(name: String): String {
        val plain = name.lowercase().replace('ё', 'е').dropWhile { !it.isLetterOrDigit() }
        if (plain.none { it in '\u00C0'..'\u024F' }) return plain
        return buildString(plain.length) {
            for (c in plain) if (c in '\u00C0'..'\u024F') append(Normalizer.normalize(c.toString(), Normalizer.Form.NFD)[0]) else append(c)
        }
    }

    private fun letter(key: String): String {
        val first = key.firstOrNull() ?: return DIGITS
        return if (first.isLetter()) first.uppercase() else DIGITS
    }

    private fun letters(keys: List<String>): List<GuidePick.Letter> {
        val found = LinkedHashMap<String, Int>()
        keys.forEachIndexed { i, key -> found.putIfAbsent(letter(key), i) }
        return found.map { (text, at) -> GuidePick.Letter(text, at) }
    }

    private const val CYRILLIC = "абвгдезийклмнопрстуфхыэіїєґў"
    private const val LATIN = "abvgdeziyklmnoprstufhyeiiegu"
    private val DOUBLE = mapOf(
        'ж' to "zh", 'ц' to "ts", 'ч' to "ch", 'ш' to "sh", 'щ' to "sch", 'ю' to "yu", 'я' to "ya", 'ъ' to "", 'ь' to "",
    )

    /** A normalized name in Latin letters, without the words the matcher leaves out of Latin ones ("hd"). */
    internal fun latin(name: String): String {
        if (name.none { it in '\u0400'..'\u04FF' }) return name
        val spelled = buildString(name.length + 4) {
            for (c in name) {
                val at = CYRILLIC.indexOf(c)
                if (at >= 0) append(LATIN[at]) else append(DOUBLE[c] ?: c)
            }
        }
        val words = spelled.split(' ')
        return words.filter { it !in EpgMatcher.NOISE }.ifEmpty { words }.joinToString(" ")
    }
}
