package tv.own.owntv.core.nav

/** Tells a sport channel or group by its name, in the languages playlists are written in. */
internal object SportNames {
    /** Beginnings of words. "Спорт" also stands for "спортивные", "sport" for "sports" and "sportklub". */
    private val STEMS = listOf(
        "sport", "спорт", "eurosport", "евроспорт", "матч", "футбол", "хоккей", "баскетбол", "теннис", "бокс",
        "football", "futbol", "fútbol", "fotbal", "fussball", "fußball", "soccer", "hockey", "basketball", "tennis",
        "boxing", "racing", "espn", "bein", "dazn", "setanta", "deport", "esport", "spor", "nba", "nhl", "nfl", "ufc",
        "رياض", "الرياض", "体育", "體育", "スポーツ", "스포츠", "खेल", "খেলা",
    )

    private val WORDS = Regex("""[\p{L}\p{N}\p{M}]+""")

    fun matches(name: String): Boolean =
        WORDS.findAll(name.lowercase()).any { word -> STEMS.any { word.value.startsWith(it) } }

    /** The same question for the channel name index: any word that begins so. */
    val FTS: String = STEMS.joinToString(" OR ") { "$it*" }
}
