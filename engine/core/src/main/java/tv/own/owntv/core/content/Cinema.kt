package tv.own.owntv.core.content

import tv.own.owntv.core.database.entity.ChannelEntity

/*
 * Films and series from a playlist that has none of its own, only cinema channels running round the clock (the
 * author's playlist: "Кино", "Кинозалы", "Сериалы"). Each such channel becomes a card: a channel that shows one
 * series all day ("VF Друзья", "StrahTV Универ ТВ") goes to Series with that show's poster, a channel of one film to
 * Films, each under its genre (cartoons, horror, Soviet films...). OK on a card opens the channel itself.
 *
 * Light by design: the split by name costs nothing and is done at once. Only the names that look like a title (no
 * genre in them) are asked of TMDB, one at a time in the background ([tv.own.owntv.core.metadata.CinemaLookup]),
 * and every answer (a miss too) is kept for a month. The same rules as the LG and Samsung app (web cinema.ts).
 */

/** A channel of the playlist with the name of its group. */
data class CinemaChannel(val channel: ChannelEntity, val group: String)

enum class CinemaKind { MOVIE, SERIES }

/** The categories of the two sections; the app gives each its name. [rank] orders them. */
enum class CinemaGenre(val rank: Int) {
    FILMS(0), SERIES(0), CARTOONS(1), CARTOON_SERIES(1),
    SOVIET(2), HORROR(2), ACTION(2), COMEDY(2), SCIFI(2), CRIME(2), WAR(2), ROMANCE(2), ADVENTURE(2), DRAMA(2),
    DOCUMENTARY(2), INDIAN(2), RETRO(2),
    CHANNELS(3), HALLS(3),
}

data class CinemaItem(
    val channel: ChannelEntity,
    val group: String,
    /** The channel's name without its brand and quality marks: "VF Друзья HD" → "Друзья". */
    val title: String,
    val kind: CinemaKind,
    val genre: CinemaGenre,
    /** "Блиндаж (2024)": a channel of one film of that year, asked of TMDB as a film. */
    val year: Int?,
)

/** What TMDB said about a title: a film or a series with its poster, or nothing (a miss is kept too). */
data class CinemaAnswer(
    val at: Long,
    val series: Boolean,
    val poster: String?,
    val year: Int?,
    val plot: String?,
    val name: String?,
    val animation: Boolean,
)

/** A card of the Films or Series screen: a film or a show TMDB found, on the channel that runs it. */
data class CinemaCard(
    val id: String,
    val channel: ChannelEntity,
    val kind: CinemaKind,
    val genre: CinemaGenre,
    val name: String,
    val posterUrl: String?,
    val year: Int?,
    val plot: String?,
    /** The channel, in the poster's corner: its logo; nothing without one. */
    val channelName: String,
    val channelLogo: String?,
)

object Cinema {
    private val IC = setOf(RegexOption.IGNORE_CASE)

    /** A group of the playlist whose channels are films, series or cartoons. */
    private val CINEMA_GROUP = Regex("кино|кинозал|фильм|сериал|мульт|cinema|movie|film|series|kino", IC)
    private val SERIES_WORD = Regex("сериал|series|ситком|sitcom|телесериал", IC)

    /** Genres by a word in the channel's name, first match wins (cartoons before the rest: "Liberty Мульт ENG"). */
    private val GENRES: List<Pair<Regex, CinemaGenre>> = listOf(
        Regex("мульт|cartoon|toon|kids|детск|дисней|disney|nick|анимац|аниме|anime", IC) to CinemaGenre.CARTOONS,
        Regex("ссср|советск|ussr|роскино|мосфильм|ленфильм|одесск", IC) to CinemaGenre.SOVIET,
        Regex("ужас|хоррор|horror|мистик|mystic", IC) to CinemaGenre.HORROR,
        Regex("боевик|action|экшн|скорост|катастроф", IC) to CinemaGenre.ACTION,
        Regex("комед|comedy|юмор|смех", IC) to CinemaGenre.COMEDY,
        Regex("фантаст|sci-?fi|фэнтези|fantas|марвел|marvel|супергеро", IC) to CinemaGenre.SCIFI,
        Regex("детектив|detective|криминал|crime|ментов|триллер|thriller|z!", IC) to CinemaGenre.CRIME,
        Regex("воен|war\\b|военн", IC) to CinemaGenre.WAR,
        Regex("мелодрам|romance|роман|любов|love|сериал.*жен", IC) to CinemaGenre.ROMANCE,
        Regex("приключ|adventure|вестерн|western", IC) to CinemaGenre.ADVENTURE,
        Regex("драм|drama", IC) to CinemaGenre.DRAMA,
        Regex("документ|docu|познават|planet|планет|природ", IC) to CinemaGenre.DOCUMENTARY,
        Regex("индийск|india|bollywood|болливуд", IC) to CinemaGenre.INDIAN,
        Regex("vhs|90-?е|80-?е|ретро|retro", IC) to CinemaGenre.RETRO,
    )

    /** Words that make a name a cinema channel, not one film or show: never asked of TMDB. */
    private val GENERIC = Regex(
        "^(?:кино|кинозал|зал|фильм|фильмы|cinema|movie|movies|film|premiere|премьер|franchise|франшиз|хит|хиты|" +
            "новинк|коллекц|collection|classic|классик|best|top|топ|mix|микс|plus|плюс|max|gold|premium|prime|эфир|" +
            "live|channel|канал|ru|rus|eng|tv|тв)\\w*$",
        IC,
    )

    private val QUALITY = Regex("\\b(?:hd|fhd|uhd|hdr|sd|4k|8k|orig|old|eng|rus|ru|ua|50|60|fps)\\b|\\+\\d+|\\(.*?\\)|\\[.*?]", IC)
    private val SPACES = Regex("\\s+")
    private val COUNTRY_END = Regex("\\s+[A-Z]{2}$")
    private val CYRILLIC = Regex("[а-яё]", IC)
    private val CYRILLIC_BRAND = Regex("^(?:триколор|кинозал|зал)\\s+(?=\\S)", IC)
    private val TV_END = Regex("\\s+(?:тв|tv)$", IC)
    private val PUNCT_END = Regex("[.,:\\-!\\s]+$")
    private val HALL = Regex("зал|hall", IC)
    private val KIDS_GROUP = Regex("мульт|детск|kids", IC)
    private val FILM_GROUP = Regex("кино|фильм|movie|film", IC)
    private val YEAR = Regex("\\((19|20)\\d\\d\\)")
    private val LETTERS = Regex("[a-zа-яё]{3}", IC)
    private val BAD_START = Regex("^[.\\d+\\s-]")
    private val DIGITS = Regex("^\\d+$")
    private val LATIN_WORD = Regex("^[a-z]+$", IC)
    private val BRAND = Regex("кино|фильм|cinema|movie|film|\\+$", IC)
    private val NOT_A_SHOW = Regex(
        "фитнес|fitness|йог|yoga|спорт|sport|музык|music|кухн|рецепт|рыбал|охот|news|новост|авто|путешеств",
        IC,
    )
    private const val MIN_TITLE = 4

    private fun clean(name: String): String = name.replace(QUALITY, " ").replace(SPACES, " ").trim()

    /** "VF Друзья HD" → "Друзья", "StrahTV Универ ТВ" → "Универ", "Kernel TV Марвел сериалы HD" → "Марвел сериалы". */
    fun title(name: String): String {
        // A country's mark at the end ("Kino AM", "Hits RO") goes first, so it is never taken for the title.
        var t = clean(name).replace(COUNTRY_END, "")
        val words = t.split(" ")
        val firstCyr = words.indexOfFirst { CYRILLIC.containsMatchIn(it) }
        if (firstCyr > 0) {
            t = words.drop(firstCyr).joinToString(" ")
        } else if (firstCyr < 0 && words.size > 1) {
            t = words.drop(1).joinToString(" ") // a Latin brand before a Latin title
        }
        // A Cyrillic brand before the title ("Триколор Сваты").
        t = t.replace(CYRILLIC_BRAND, "")
        t = t.replace(COUNTRY_END, "").replace(TV_END, "").replace(PUNCT_END, "").trim()
        return t.ifEmpty { name.trim() }
    }

    fun isCinemaGroup(group: String): Boolean = CINEMA_GROUP.containsMatchIn(group)

    /** The genre by the name; without one, by the playlist's own group: TV film channels apart from the halls. */
    fun genreOf(name: String, group: String): CinemaGenre {
        GENRES.firstOrNull { it.first.containsMatchIn(name) }?.let { return it.second }
        if (KIDS_GROUP.containsMatchIn(group)) return CinemaGenre.CARTOONS
        return if (HALL.containsMatchIn(group)) CinemaGenre.HALLS else CinemaGenre.CHANNELS
    }

    /** A title worth asking TMDB about: a name of a show or a film, not a genre or a brand. */
    @Suppress("ReturnCount", "CyclomaticComplexMethod")
    fun lookupTitle(title: String, channelName: String, group: String, year: Int?): String? {
        val t = title
        // Only a round-the-clock hall shows one series or one film; a TV film channel ("Дом Кино") never does.
        if (year == null && !HALL.containsMatchIn(group)) return null
        if (t.length < MIN_TITLE || !LETTERS.containsMatchIn(t) || BAD_START.containsMatchIn(t)) return null
        if (GENRES.any { it.first.containsMatchIn(channelName) } || SERIES_WORD.containsMatchIn(t)) return null
        if (t.split(" ").all { GENERIC.matches(it) || DIGITS.matches(it) }) return null
        // One English word is a genre hall ("Zombie", "Criminal"), not a show's name.
        if (year == null && LATIN_WORD.matches(t)) return null
        // A channel's brand, not a show: "Кинохит", "Дом Кино", "Иллюзион+".
        if (BRAND.containsMatchIn(t)) return null
        // A hall of something else than a show: fitness, music, cooking, fishing.
        if (NOT_A_SHOW.containsMatchIn(t)) return null
        return t
    }

    fun lookupTitle(item: CinemaItem): String? = lookupTitle(item.title, item.channel.name, item.group, item.year)

    /** The key an answer is kept under. */
    fun answerKey(title: String): String = title.lowercase().replace('ё', 'е')

    /**
     * Every cinema channel as an item. [known] holds TMDB's answers by title: a title found there as a series
     * moves the channel to Series, with the show's poster. The rest are films under their genre.
     */
    fun items(channels: List<CinemaChannel>, known: (String) -> CinemaAnswer?): List<CinemaItem> {
        val out = ArrayList<CinemaItem>()
        // One card per channel: the same one from several sources ("Дом Кино" three times) is shown once, the first.
        val seen = HashSet<String>()
        for ((c, group) in channels) {
            if (!isCinemaGroup(group)) continue
            val same = clean(c.name).lowercase().replace('ё', 'е')
            if (!seen.add(same)) continue
            val year = YEAR.find(c.name)?.value?.substring(1, 5)?.toIntOrNull()
            val title = title(c.name)
            val byGroup = SERIES_WORD.containsMatchIn(group) && !FILM_GROUP.containsMatchIn(group)
            // Only a title worth asking is looked up: an answer kept from before for a name now left out is not used.
            val asked = if (lookupTitle(title, c.name, group, year) != null) known(title) else null
            // One show on several halls ("Триколор Сваты", "VF Сваты"): one card, the first hall.
            if (asked?.poster != null && !seen.add("show:${answerKey(title)}")) continue
            val series = byGroup || SERIES_WORD.containsMatchIn(c.name) || (asked?.poster != null && asked.series)
            // A cartoon by TMDB's genre or by the name: under the cartoons of its section.
            val cartoon = (asked?.poster != null && asked.animation) || genreOf(c.name, group) == CinemaGenre.CARTOONS
            val genre = when {
                series -> if (cartoon) CinemaGenre.CARTOON_SERIES else CinemaGenre.SERIES
                cartoon -> CinemaGenre.CARTOONS
                // A film of one year is a film of its own, under "Films" (its poster from TMDB), not a genre channel.
                year != null -> CinemaGenre.FILMS
                else -> genreOf(c.name, group)
            }
            out += CinemaItem(c, group, title, if (series) CinemaKind.SERIES else CinemaKind.MOVIE, genre, year)
        }
        return out
    }

    /** The categories of one section: own films first, genres by size, the plain channels and halls last. */
    fun categories(cards: List<CinemaCard>, kind: CinemaKind): List<Pair<CinemaGenre, Int>> =
        cards.filter { it.kind == kind }.groupingBy { it.genre }.eachCount().entries
            .sortedWith(compareBy<Map.Entry<CinemaGenre, Int>> { it.key.rank }.thenByDescending { it.value })
            .map { it.key to it.value }

    /**
     * The cards: only the films and shows TMDB found, each with its poster (a channel without one is not a film
     * to pick here). [imageBase] is put before TMDB's poster path.
     */
    fun cards(items: List<CinemaItem>, known: (String) -> CinemaAnswer?, imageBase: String): List<CinemaCard> =
        items.mapNotNull { i ->
            val answer = lookupTitle(i)?.let(known)
            val poster = answer?.poster ?: return@mapNotNull null
            val channelName = clean(i.channel.name).ifEmpty { i.title }
            CinemaCard(
                id = "cin-${i.channel.id}",
                channel = i.channel,
                kind = i.kind,
                genre = i.genre,
                name = answer.name?.takeIf { it.isNotBlank() } ?: channelName,
                posterUrl = "$imageBase$poster",
                year = answer.year,
                plot = answer.plot,
                channelName = channelName,
                channelLogo = i.channel.logoUrl?.takeIf { it.isNotBlank() },
            )
        }
}
