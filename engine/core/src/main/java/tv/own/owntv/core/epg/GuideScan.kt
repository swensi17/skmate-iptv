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

        val hash = text.hashCode()
        val tightHash = tight.hashCode()

        /** 0 when the name has no digits. */
        val digitHash = digitKey.hashCode()

        constructor(text: String) : this(text, EpgMatcher.digitRuns(text), EpgMatcher.tokens(text))
    }

    /** The guide's names as plain numbers side by side: most pairs are settled without opening either string. */
    private class Names(private val all: List<Name>) {
        private val length = IntArray(all.size) { all[it].text.length }
        private val hash = IntArray(all.size) { all[it].text.hashCode() }
        private val tight = IntArray(all.size) { all[it].tight.hashCode() }
        private val digits = IntArray(all.size) { all[it].digitKey.hashCode() }
        private val first = CharArray(all.size) { all[it].text.firstOrNull() ?: ' ' }
        private val letters = LongArray(all.size) { all[it].letters }
        private val words = LongArray(all.size) { all[it].words }

        /** The score of [a] with name [i], or some value below [need] when it cannot reach that. */
        fun score(a: Name, i: Int, need: Double): Double {
            if (length[i] == 0) return 0.0
            val named = hash[i] == a.hash || tight[i] == a.tightHash
            if (!named) {
                val sameDigits = digits[i] == a.digitHash
                if (!sameDigits && a.digitHash != 0 && digits[i] != 0 && EpgMatcher.DIGIT_MISMATCH_CAP < need) return 0.0
                if (words[i] and a.words == 0L && atMost(a, i) < need) return 0.0
            }
            return score(a, all[i], need, letters = atMost(a, i) >= need)
        }

        /** The most [EpgMatcher.jaroWinkler] can give: letters only one of the names has never match. */
        private fun atMost(a: Name, i: Int): Double {
            val la = a.text.length
            val lb = length[i]
            val matches = minOf(la - (a.letters and letters[i].inv()).countOneBits(), lb - (letters[i] and a.letters.inv()).countOneBits())
            if (matches <= 0) return 0.0
            val jaro = (matches.toDouble() / la + matches.toDouble() / lb + 1.0) / 3.0
            return if (a.text[0] == first[i]) jaro + PREFIX_MOST * (1 - jaro) else jaro
        }
    }

    private val names = Names(candidates.map { Name(it.normName, it.normNameDigits, it.normNameTokens) })
    private val ids = Names(candidates.map { Name(it.normId, it.normIdDigits, it.normIdTokens) })
    private val shifts = IntArray(candidates.size) { candidates[it].shift }

    fun best(channelName: String, minScore: Double): EpgMatcher.Result? = best(key(channelName), minScore)

    fun best(key: Key, minScore: Double): EpgMatcher.Result? {
        if (key.name.isEmpty()) return null
        val target = Name(key.name)
        var found = -1
        var foundScore = 0.0
        for (i in candidates.indices) {
            val penalty = if (shifts[i] != key.shift) EpgMatcher.TZ_MISMATCH_PENALTY else 0.0
            val need = maxOf(minScore, foundScore) + penalty - ROUNDING
            val score = maxOf(names.score(target, i, need), ids.score(target, i, need)) - penalty
            if (score >= minScore && (found < 0 || score > foundScore)) {
                found = i
                foundScore = score
                if (score == 1.0) break // perfect match, nothing can beat it
            }
        }
        return candidates.getOrNull(found)?.let { EpgMatcher.Result(it.epgChannelId, it.displayName, foundScore) }
    }

    private companion object {
        const val BITS = 63
        const val SPACED_FROM = 3
        const val PREFIX_MOST = 0.4

        /** Room for the last digit of a sum of fractions, so a pair on the very edge is scored in full. */
        const val ROUNDING = 1e-9
        const val DIGITS_AT = 20

        /** The pair in full; [letters] is false when their spelling alone cannot bring it to [need]. */
        fun score(a: Name, b: Name, need: Double, letters: Boolean): Double {
            if (a.text == b.text) return 1.0
            if (a.text.length > SPACED_FROM && a.tight == b.tight) return EpgMatcher.SPACING_ONLY
            val cap = when {
                a.digitKey == b.digitKey -> 1.0
                a.digitKey.isNotEmpty() && b.digitKey.isNotEmpty() -> EpgMatcher.DIGIT_MISMATCH_CAP
                else -> EpgMatcher.DIGIT_MISSING_CAP
            }
            if (cap < need) return 0.0
            val spelling = if (letters) jaroWinkler(a.text, b.text) else 0.0
            val common = 2.0 * a.tokens.count { it in b.tokens } / (a.tokens.size + b.tokens.size)
            return minOf(maxOf(spelling, common), cap)
        }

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
