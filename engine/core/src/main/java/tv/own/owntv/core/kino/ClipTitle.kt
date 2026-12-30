package tv.own.owntv.core.kino

/**
 * A channel writes everything into a title: "240 минут лучших миссий Черепашек-ниндзя 💥 Часть 3 | TMNT (2012) |
 * Nickelodeon Cyrillic". Here is left what a viewer calls the video by: "240 минут лучших миссий Черепашек-ниндзя, часть 3".
 */
object ClipTitle {
    private const val ROOM = 64

    /** The first piece says enough by itself. */
    private const val ENOUGH = 34
    private const val LOUD = 40
    private const val QUIET = 20

    /** Pictures, their joins and arrows. */
    private val Picture = Regex(
        """[\x{1F000}-\x{1FBFF}\u2190-\u21FF\u2300-\u27BF\u2B00-\u2BFF\u3030\u303D\u3297\u3299\u200D\uFE0E\uFE0F\u20E3]+""",
    )
    private val Brackets = any(
        """\s*[(\[](?:[^)\]]*(?:lyrics?|official|video|audio|visuali[sz]er|короткометражка|премьера|новая серия!?|новинка|""" +
            """full hd|hd|4k|сборник|интеллектуальная игра)[^)\]]*)[)\]]""",
    )
    private val Numbered = any(
        """^(?:сер(?:ия|ии)\s*\d+(?:\s*[-–—]\s*\d+)?|""" +
            """\d+(?:\s*[-–—]\s*\d+)?\s*(?:-?[а-яё]{1,2}\s+)?(?:сери[яий]|сезон|выпуск|часть|эпизод)|""" +
            """(?:часть|выпуск|сезон|эпизод)\s*[#№]?\s*\d+|[#№]\s*\d+|трейлер)$""",
    )

    /** A piece made only of these says nothing about the video. */
    private val Empty = any(
        """^(?:мультик\S*|мультфильм\S*|мультсериал\S*|для|детей|дет\S*|все|всё|сери[йияю]|подряд|нов\S*|премьер\S*|на|""" +
            """канале|канал\S*|сборник\S*|коллекци\S*|лучш\S*|про|смотр\S*|онлайн|бесплатно|в|хорошем|качестве|full|hd|4k|""" +
            """2d|3d|official|video|nickelodeon|cyrillic|союзмультфильм\S*|cartoon|network|россия|уже|okko|криминал\S*|""" +
            """остросюжетн\S*|познавательн\S*|скоро|детектив\S*|драма|комеди\S*|боевик\S*|мелодрам\S*|триллер\S*|""" +
            """биографи\S*|фэнтези|приключени[ея]|военн\S*|историческ\S*|фильм\S*|и|из|сезон\S*|объясняем|""" +
            """(?:19|20)\d\d(?:\s*года?)?|\d+\s*мин\S*)$""",
    )

    /** What some channels end every title with. */
    private val Tail = any(
        """([.!?]?)\s*(?:(?:[-–—]\s*)?(?:full\s+hd|премьера на канале.*|""" +
            """союзмультфильм(?:\s*[-–—]?\s*(?:hd|\d{4}(?:\s*год)?))?)|(?:быстрый\s+)?рецепты? от [^.!?|]{3,30})\s*$""",
    )
    private val Bracketed = any("""\s*\((сери[яи]\s*\d+[^)]*|трейлер)\)""")
    private val Nick = Regex("""(^|\s)@[^\s]+""")
    private val Tag = Regex("""(^|\s)#(?!\d)[^\s#]+""")
    private val Border = Regex("""\s*\|+\s*|\s+I\s+(?=[А-ЯЁ])|\s+/\s+""")
    private val Space = Regex("""\s+""")
    private val Edges = Regex("""^[\s\-–—:;,.!·•*]+|[\s\-–—:;,·•*]+$""")
    private val Said = any("""[0-9a-zа-яё]""")
    private val Russian = any("""[а-яё]""")
    private val RussianWord = any("""[а-яё]{3}""")
    private val Large = Regex("""[А-ЯЁ]{3}""")
    private val Small = Regex("""[а-яё]""")
    private val SmallWord = Regex("""[а-яё]{3}""")
    private val Word = Regex("""[a-zа-я0-9]+""")
    private val Ended = Regex("""[!?.…]$""")
    private val BeforeMark = Regex("""\s+([,.!?])""")
    private val Twice = Regex("""([!?])\1+""")

    private fun any(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)
    private fun words(text: String): List<String> = Word.findAll(plain(text)).map { it.value }.toList()
    private infix fun Regex.isIn(text: String): Boolean = containsMatchIn(text)

    /** [raw] of the channel named [channel]. */
    fun of(raw: String, channel: String = ""): String {
        val all = pieces(raw)
        val own = words(channel)
        val isRussian = Russian isIn raw
        val said = all.filterIndexed { at, piece ->
            Numbered isIn piece || !isEmpty(piece, at, own) && !(isRussian && at > 0 && isAgain(piece, all))
        }
        val made = joined(ordered(said, all)).replace(BeforeMark, "$1").replace(Twice, "$1")
        return made.ifEmpty { raw.trim() }
    }

    private fun pieces(raw: String): List<String> = raw.replace('\u00A0', ' ')
        .replace(Brackets, " ").replace(Nick, " ").replace(Tag, " ").replace(Picture, " | ")
        .replace(Bracketed, " | $1 | ").replaceFirst(Tail, "$1")
        .split(Border).map { it.replace(Space, " ").replace(Edges, "") }.filter { Said isIn it }

    private fun isEmpty(piece: String, at: Int, own: List<String>) =
        words(piece).all { Empty isIn it || (at > 0 && it in own) }

    /** The same name once more in Latin letters. */
    private fun isAgain(piece: String, all: List<String>) = !(Russian isIn piece) &&
        all.any { it != piece && RussianWord isIn it && !(Numbered isIn it) }

    /** "Милиционер расследует серию убийств | ГРАЧИ | серии 1-4": the capitals between the lines are the film's name. */
    private fun ordered(said: List<String>, all: List<String>): List<String> {
        val first = said.firstOrNull() ?: return said
        val isLong = first.length > QUIET && SmallWord isIn first
        val loud = said.withIndex().firstOrNull { (i, piece) ->
            isLong && i > 0 && piece.length < LOUD && isLoud(piece) && all.indexOf(piece) < all.lastIndex
        }?.index ?: return said
        return listOf(said[loud]) + said.drop(loud + 1).filter { Numbered isIn it }
    }

    private fun isLoud(piece: String) = Large isIn piece && !(Small isIn piece)

    private fun joined(pieces: List<String>): String {
        var out = ""
        val said = HashSet<String>()
        pieces.forEachIndexed { i, piece ->
            val roots = words(piece).map(::stem)
            val isNumber = Numbered isIn piece
            val isOver = out.length + piece.length > ROOM && (i > 1 || out.length > ENOUGH)
            val isSpare = isOver || said.containsAll(roots)
            if (i > 0 && !isNumber && isSpare) return@forEachIndexed
            out += when {
                out.isEmpty() -> piece
                isNumber -> ", ${piece.lowercase()}"
                Ended isIn out -> " $piece"
                else -> ". $piece"
            }
            said += roots
        }
        return out
    }
}

/** Small letters, and one "е" for both. */
internal fun plain(text: String): String = text.lowercase().replace('ё', 'е')

/** Without its ending: "Черепашек" and "Черепашки" are one word. */
internal fun stem(word: String): String = when {
    word.length > LONG_WORD -> word.dropLast(LONG_END)
    word.length > SHORT_WORD -> word.dropLast(1)
    else -> word
}

private const val LONG_WORD = 7
private const val LONG_END = 3
private const val SHORT_WORD = 4
