package tv.own.owntv.core.epg

/**
 * One guide's names laid out for comparing thousands of channels with them, one after another.
 *
 * The answers are those of [EpgMatcher.scoreNormalized] over every pair, to the last digit; only the work is less.
 * A pair is scored in full when it can still beat the best found so far: how alike two names may be at most is told by
 * their lengths and the letters they have, and most pairs of a long list are out by that alone. 20,000 channels
 * against 3,000 guide names kept a core of a weak TV busy for minutes after every guide download.
 */
internal class GuideScan(private val candidates: List<EpgMatcher.Prepared>) {

    /** What a channel's name is looked up by: two names with the same key have the same answer. */
    data class Key(val name: String, val shift: Int)

    fun key(channelName: String) = Key(EpgMatcher.normalizeForEpg(channelName), EpgMatcher.tzShift(channelName))

    /** A normalized name and what its comparisons need, worked out once. */
    private class Name(val text: String, val digits: List<String>, val tokens: Set<String>) {
        val tight = text.replace(" ", "")
        val digitKey = digits.joinToString(" ")
        val letters = text.fold(0L) { mask, c -> mask or letterBit(c) }
        val words = tokens.fold(0L) { mask, word -> mask or (1L shl (word.hashCode() and BITS)) }

        constructor(text: String) : this(text, EpgMatcher.digitRuns(text), EpgMatcher.tokens(text))
    }

    private val names = Array(candidates.size) { i -> candidates[i].let { Name(it.normName, it.normNameDigits, it.normNameTokens) } }
    private val ids = Array(candidates.size) { i -> candidates[i].let { Name(it.normId, it.normIdDigits, it.normIdTokens) } }

    fun best(channelName: String, minScore: Double): EpgMatcher.Result? = best(key(channelName), minScore)

    fun best(key: Key, minScore: Double): EpgMatcher.Result? {
        if (key.name.isEmpty()) return null
        val target = Name(key.name)
        var found = -1
        var foundScore = 0.0
        for (i in candidates.indices) {
            val penalty = if (candidates[i].shift != key.shift) EpgMatcher.TZ_MISMATCH_PENALTY else 0.0
            val need = maxOf(minScore, foundScore) + penalty - ROUNDING
            val score = maxOf(score(target, names[i], need), score(target, ids[i], need)) - penalty
            if (score >= minScore && (found < 0 || score > foundScore)) {
                found = i
                foundScore = score
                if (score == 1.0) break // perfect match, nothing can beat it
            }
        }
        return candidates.getOrNull(found)?.let { EpgMatcher.Result(it.epgChannelId, it.displayName, foundScore) }
    }

    /** The score of the pair, or some value below [need] when it cannot reach that. */
    private fun score(a: Name, b: Name, need: Double): Double {
        if (a.text.isEmpty() || b.text.isEmpty()) return 0.0
        if (a.text == b.text) return 1.0
        if (a.text.length > SPACED_FROM && a.tight == b.tight) return EpgMatcher.SPACING_ONLY
        val cap = when {
            a.digitKey == b.digitKey -> 1.0
            a.digitKey.isNotEmpty() && b.digitKey.isNotEmpty() -> EpgMatcher.DIGIT_MISMATCH_CAP
            else -> EpgMatcher.DIGIT_MISSING_CAP
        }
        if (cap < need) return 0.0
        val letters = if (atMost(a, b) < need) 0.0 else jaroWinkler(a.text, b.text)
        val words = if (a.words and b.words == 0L) 0.0 else 2.0 * a.tokens.count { it in b.tokens } / (a.tokens.size + b.tokens.size)
        return minOf(maxOf(letters, words), cap)
    }

    /** The most [EpgMatcher.jaroWinkler] can give: letters only one of the names has never match. */
    private fun atMost(a: Name, b: Name): Double {
        val la = a.text.length
        val lb = b.text.length
        val matches = minOf(la - (a.letters and b.letters.inv()).countOneBits(), lb - (b.letters and a.letters.inv()).countOneBits())
        if (matches <= 0) return 0.0
        val jaro = (matches.toDouble() / la + matches.toDouble() / lb + 1.0) / 3.0
        return if (a.text[0] == b.text[0]) jaro + PREFIX_MOST * (1 - jaro) else jaro
    }

    private companion object {
        const val BITS = 63
        const val SPACED_FROM = 3
        const val PREFIX_MOST = 0.4

        /** Room for the last digit of a sum of fractions, so a pair on the very edge is scored in full. */
        const val ROUNDING = 1e-9
        const val DIGITS_AT = 20

        /** Latin and Cyrillic letters and the digits each have a bit of their own; other scripts share them. */
        fun letterBit(c: Char): Long = 1L shl (if (c in '0'..'9') DIGITS_AT + (c - '0') else c.code and BITS)

        /** [EpgMatcher.jaroWinkler] with the matched letters kept in two numbers instead of two new arrays a pair. */
        fun jaroWinkler(a: String, b: String): Double {
            if (a.length > BITS || b.length > BITS) return EpgMatcher.jaroWinkler(a, b)
            val reach = maxOf(a.length, b.length) / 2 - 1
            var inA = 0L
            var inB = 0L
            for (i in a.indices) {
                val c = a[i]
                val end = minOf(i + reach + 1, b.length)
                var j = maxOf(0, i - reach)
                while (j < end && (b[j] != c || inB ushr j and 1L != 0L)) j++
                if (j < end) {
                    inA = inA or (1L shl i)
                    inB = inB or (1L shl j)
                }
            }
            if (inA == 0L) return 0.0
            val m = inA.countOneBits().toDouble()
            val jaro = (m / a.length + m / b.length + (m - swapped(a, b, inA, inB) / 2.0) / m) / 3.0
            var prefix = 0
            val most = minOf(4, minOf(a.length, b.length))
            while (prefix < most && a[prefix] == b[prefix]) prefix++
            return jaro + prefix * 0.1 * (1 - jaro)
        }

        /** Matched letters that stand in another order. */
        private fun swapped(a: String, b: String, inA: Long, inB: Long): Int {
            var left = inA
            var right = inB
            var count = 0
            while (left != 0L) {
                if (a[left.countTrailingZeroBits()] != b[right.countTrailingZeroBits()]) count++
                left = left and (left - 1)
                right = right and (right - 1)
            }
            return count
        }
    }
}
