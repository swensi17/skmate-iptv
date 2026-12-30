package tv.own.owntv.core.epg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** The quick scan answers what comparing every pair in full answers. */
class GuideScanTest {
    private val random = Random(7)
    private val words = listOf(
        "Первый", "канал", "Россия", "Матч", "ТВ", "Спорт", "Кино", "Премьера", "Дом", "Дождь", "НТВ", "Звезда",
        "Sky", "Sports", "Sport", "News", "Movie", "Movies", "Discovery", "Discover", "Euro", "Eurosport", "TF1", "Series",
        "HD", "4K", "FR", "UK", "+2", "-1", "1", "2", "02", "24", "Е", "E", "قناة", "٢", "мир", "мира", "tv1000", "tv 1000",
        "Very-long-name-of-a-channel-that-goes-on-and-on-past-the-sixty-third-letter-of-its-name",
    )

    private fun name(): String {
        val plain = List(random.nextInt(1, 5)) { words.random(random) }.joinToString(if (random.nextInt(6) == 0) "" else " ")
        if (plain.length < 3 || random.nextInt(3) != 0) return plain
        // A typo: one letter gone, or two of them in each other's place.
        val at = random.nextInt(plain.length - 1)
        return if (random.nextBoolean()) plain.removeRange(at, at + 1) else plain.replaceRange(at, at + 2, "${plain[at + 1]}${plain[at]}")
    }

    private fun everyPair(channel: String, candidates: List<EpgMatcher.Prepared>, minScore: Double): EpgMatcher.Result? {
        val target = EpgMatcher.normalizeForEpg(channel)
        if (target.isEmpty()) return null
        var best: EpgMatcher.Result? = null
        for (c in candidates) {
            val alike = maxOf(EpgMatcher.scoreNormalized(target, c.normName), EpgMatcher.scoreNormalized(target, c.normId))
            val score = alike - if (c.shift != EpgMatcher.tzShift(channel)) EpgMatcher.TZ_MISMATCH_PENALTY else 0.0
            if (score >= minScore && (best == null || score > best.score)) best = EpgMatcher.Result(c.epgChannelId, c.displayName, score)
        }
        return best
    }

    @Test
    fun `finds the same channel with the same score as every pair compared in full`() {
        val candidates = EpgMatcher.prepare(
            List(400) { i -> EpgMatcher.Candidate(if (i % 3 == 0) name() else "id$i", name().takeIf { i % 7 != 0 }) },
        )
        val scan = GuideScan(candidates)
        val channels = List(1500) { name() }
        for (minScore in listOf(EpgMatcher.REVIEW_THRESHOLD, EpgMatcher.AUTO_THRESHOLD, 0.0)) {
            val full = channels.map { everyPair(it, candidates, minScore) }
            assertEquals(full, channels.map { scan.best(it, minScore) })
            assertTrue(full.any { it != null && it.score < 1.0 })
        }
    }
}
