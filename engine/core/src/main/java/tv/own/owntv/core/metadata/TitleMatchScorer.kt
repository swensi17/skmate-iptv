package tv.own.owntv.core.metadata

import kotlin.math.abs

/** Shared title/year confidence used by on-demand metadata and reverse Trending matching. */
object TitleMatchScorer {
    fun score(
        query: String,
        queryYear: Int?,
        localizedTitle: String,
        originalTitle: String?,
        candidateYear: Int?,
    ): Double {
        val normalizedQuery = fold(query)
        var score = maxOf(
            titleSimilarity(normalizedQuery, localizedTitle),
            originalTitle?.let { titleSimilarity(normalizedQuery, it) } ?: 0.0,
        )
        if (queryYear != null && candidateYear != null) {
            score += when (abs(queryYear - candidateYear)) {
                0 -> 0.15
                1 -> 0.0
                else -> -0.35
            }
        }
        return score.coerceIn(0.0, 1.0)
    }

    /**
     * A Russian name in an app of another language: TMDB finds the film by it but answers with names of other
     * letters, so there is nothing to compare. The year alone decides then, and the best known film of it.
     */
    fun byYear(query: String, year: Int?, hits: List<MetadataSearchResult>): MetadataSearchResult? {
        if (year == null || !isCyrillic(query)) return null
        return hits.filter { it.year == year && !isCyrillic(it.title) && !isCyrillic(it.originalTitle.orEmpty()) }.maxByOrNull { it.popularity }
    }

    /** By the letters themselves: a script class in a Regex is refused by Android and stops the app. */
    private fun isCyrillic(text: String): Boolean = text.any { it in CYRILLIC }

    private fun titleSimilarity(query: String, candidate: String): Double {
        val title = fold(candidate)
        if (query.isBlank() || title.isBlank()) return 0.0
        return when {
            query == title || query.replace(" ", "") == title.replace(" ", "") -> 1.0
            title.contains(query) || query.contains(title) -> 0.75
            else -> tokenOverlap(query, title)
        }
    }

    /**
     * The words alone, the same for both sides: "Елки 3" is "Ёлки 3" and "Mr Robot" is "Mr. Robot". A title
     * of nothing but signs keeps them.
     */
    private fun fold(text: String): String {
        val lower = text.lowercase().replace('ё', 'е').trim()
        return lower.replace(NOT_A_WORD, " ").trim().ifBlank { lower }
    }

    private fun tokenOverlap(a: String, b: String): Double {
        val left = a.split(WORD_SPLIT).filter { it.isNotBlank() }.toSet()
        val right = b.split(WORD_SPLIT).filter { it.isNotBlank() }.toSet()
        if (left.isEmpty() || right.isEmpty()) return 0.0
        val intersection = left.intersect(right).size.toDouble()
        return intersection / (left.size + right.size - intersection)
    }

    private val CYRILLIC = '\u0400'..'\u04FF'
    private val WORD_SPLIT = Regex("""\s+""")
    private val NOT_A_WORD = Regex("""[^\p{L}\p{M}\p{N}]+""")
}
