package tv.own.owntv.core.metadata

import org.json.JSONArray
import org.json.JSONObject

/**
 * What the title page shows beyond the description: all of it comes with the one details request and is kept
 * as one JSON column. An empty one says that TMDB was asked and has nothing, so it is not asked again.
 */
data class MetadataExtras(
    val tagline: String? = null,
    /** TMDB's own word: "Released", "Post Production", "Returning Series". */
    val status: String? = null,
    val runtimeMin: Int? = null,
    /** `yyyy-MM-dd` */
    val date: String? = null,
    /** In dollars; null when TMDB does not know it (it says 0 then). */
    val budget: Long? = null,
    /** "13+", "PG". */
    val age: String? = null,
    /** ISO 3166-1 codes: their names are the device's to say, in the app's language. */
    val countries: List<String> = emptyList(),
    val companies: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
) {
    fun toJson(): String = JSONObject().apply {
        put("tagline", tagline)
        put("status", status)
        put("runtime", runtimeMin)
        put("date", date)
        put("budget", budget)
        put("age", age)
        putList("countries", countries)
        putList("companies", companies)
        putList("tags", tags)
    }.toString()

    private fun JSONObject.putList(name: String, list: List<String>) {
        if (list.isNotEmpty()) put(name, JSONArray(list))
    }

    companion object {
        private const val MOST_NAMES = 30
        private const val HOME = "US"

        /** Null for a row cached before this column, or one that cannot be read. */
        fun parse(json: String?): MetadataExtras? {
            if (json.isNullOrBlank()) return null
            val o = runCatching { JSONObject(json) }.getOrNull() ?: return null
            return MetadataExtras(
                tagline = o.text("tagline"),
                status = o.text("status"),
                runtimeMin = o.optInt("runtime").takeIf { it > 0 },
                date = o.text("date"),
                budget = o.optLong("budget").takeIf { it > 0 },
                age = o.text("age"),
                countries = o.optJSONArray("countries").texts(),
                companies = o.optJSONArray("companies").texts(),
                tags = o.optJSONArray("tags").texts(),
            )
        }

        /** From TMDB's details of a film or a show; [region] is whose age mark is wanted first. */
        fun of(details: JSONObject, region: String): MetadataExtras = MetadataExtras(
            tagline = details.text("tagline"),
            status = details.text("status"),
            runtimeMin = (details.optInt("runtime").takeIf { it > 0 } ?: details.optJSONArray("episode_run_time")?.optInt(0))?.takeIf { it > 0 },
            date = details.text("release_date") ?: details.text("first_air_date"),
            budget = details.optLong("budget").takeIf { it > 0 },
            age = age(details, region),
            countries = details.optJSONArray("production_countries").objects().mapNotNull { it.text("iso_3166_1") }
                .ifEmpty { details.optJSONArray("origin_country").texts() }.distinct(),
            companies = details.optJSONArray("production_companies").names(),
            tags = details.optJSONObject("keywords").let { it?.optJSONArray("keywords") ?: it?.optJSONArray("results") }.names(),
        )

        private fun age(details: JSONObject, region: String): String? {
            val films = details.optJSONObject("release_dates")?.optJSONArray("results").objects()
                .associate { it.optString("iso_3166_1") to it.optJSONArray("release_dates").objects().firstNotNullOfOrNull { d -> d.text("certification") } }
            val shows = details.optJSONObject("content_ratings")?.optJSONArray("results").objects()
                .associate { it.optString("iso_3166_1") to it.text("rating") }
            val marks = films + shows
            return listOf(region, HOME).firstNotNullOfOrNull { marks[it]?.let(::ageMark) }
        }

        /** An age said as an age: "PG-13" is 13+; a mark without one ("PG") stays as it is. "NR" says nothing. */
        internal fun ageMark(mark: String): String? = when (mark) {
            "NR", "UR", "Not Rated" -> null
            "R", "TV-MA" -> "17+"
            "NC-17" -> "18+"
            else -> Regex("""^(?:PG-|TV-|TV-Y)?(\d{1,2})\+?$""").find(mark)?.let { "${it.groupValues[1]}+" } ?: mark
        }

        private fun JSONObject.text(name: String): String? = optString(name).trim().takeIf { it.isNotEmpty() && it != "null" }

        private fun JSONArray?.objects(): List<JSONObject> =
            this?.let { a -> (0 until a.length()).mapNotNull(a::optJSONObject) }.orEmpty()

        private fun JSONArray?.texts(): List<String> =
            this?.let { a -> (0 until a.length()).map(a::optString).filter { it.isNotBlank() } }.orEmpty()

        private fun JSONArray?.names(): List<String> = objects().mapNotNull { it.text("name") }.distinct().take(MOST_NAMES)
    }
}
