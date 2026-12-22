package tv.own.owntv.core.content

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartSearchTest {

    @Test
    fun normalizeFoldsCaseYoAccentsAndApostrophes() {
        assertEquals("первый канал", SearchText.normalize("  ПЕРВЫЙ   Канал "))
        assertEquals("елка", SearchText.normalize("Ёлка"))
        assertEquals("cafe", SearchText.normalize("Café"))
        assertEquals("ozbekiston", SearchText.normalize("O‘zbekiston"))
        assertEquals("tv 1000", SearchText.normalize("TV-1000"))
        assertEquals("йошкар ола", SearchText.normalize("Йошкар-Ола"))
        assertEquals("ўзбекистон", SearchText.normalize("Ўзбекистон"))
        assertEquals("", SearchText.normalize("--- "))
    }

    @Test
    fun wrongLayoutIsRecognised() {
        assertEquals("телеканал", KeyboardLayouts.swapped("ntktrfyfk"))
        assertEquals("комедия", KeyboardLayouts.swapped("rjvtlbz"))
        assertEquals("discovery", KeyboardLayouts.swapped("вшысщмукн"))
        assertNull(KeyboardLayouts.swapped("1234"))
    }

    @Test
    fun transliterationBothWays() {
        assertEquals("kino", KeyboardLayouts.toLatin("кино"))
        assertEquals("kharkiv", KeyboardLayouts.toLatin("харкив"))
        assertEquals("xorazm", KeyboardLayouts.toLatin("хоразм", uzbek = true))
        assertEquals("кино", KeyboardLayouts.toCyrillic("kino"))
        assertEquals("шоу", KeyboardLayouts.toCyrillic("shou"))
        assertEquals("тошкент", KeyboardLayouts.toCyrillic("toshkent", uzbek = true))
        assertEquals("ҳаёт", KeyboardLayouts.toCyrillic("hayot", uzbek = true))
    }

    @Test
    fun variantsStartWithTypedAndStayBounded() {
        val v = QueryVariants.of("Ntktrfyfk")
        assertEquals("ntktrfyfk", v.typed)
        assertTrue("телеканал" in v.all)
        assertTrue(v.all.size <= QueryVariants.MAX_VARIANTS)
        assertEquals(v.all, v.all.distinct())
        assertTrue(QueryVariants.of("   ").all.isEmpty())
    }

    @Test
    fun variantsCoverTranslit() {
        assertTrue("кино" in QueryVariants.of("kino").all)
        assertTrue("kino" in QueryVariants.of("КИНО").all)
    }

    @Test
    fun likeFormsCoverSqliteCaseSensitivity() {
        val forms = QueryVariants.of("футбол").likeForms()
        assertTrue("футбол" in forms)
        assertTrue("ФУТБОЛ" in forms)
        assertTrue("Футбол" in forms)
        assertTrue(forms.size <= QueryVariants.MAX_LIKE_FORMS)
    }

    /** SQLite reads ASCII letters alike in either case: three spellings of one word were three passes over the table. */
    @Test
    fun likeFormsAskAnAsciiWordOnce() {
        val forms = QueryVariants.of("matrix").likeForms()
        assertEquals(1, forms.count { it.equals("matrix", ignoreCase = true) })
        assertEquals(forms.size, forms.distinctBy { form -> form.map { if (it in 'A'..'Z') it.lowercaseChar() else it } }.size)
    }

    /** LIKE keeps "ё" and "е" apart; a short word stays as typed, or it would match nearly everything. */
    @Test
    fun likeFormsLetYoStandForE() {
        assertTrue("Ч_рно_" in QueryVariants.of("черное").likeForms())
        assertTrue("Не" in QueryVariants.of("не").likeForms())
    }

    @Test
    fun fuzzyPrefixesTakeTheLongestWord() {
        assertEquals(listOf("dis"), QueryVariants.of("the discovry").fuzzyPrefixes().take(1))
        assertTrue(QueryVariants.of("tv").fuzzyPrefixes().isEmpty())
    }

    @Test
    fun rankOrdersExactPrefixWordSubstringFuzzy() {
        val q = QueryVariants.of("disc")
        assertEquals(SearchRank.EXACT, SearchRank.score("Disc", q))
        assertEquals(SearchRank.PREFIX, SearchRank.score("Discovery Channel", q))
        assertEquals(SearchRank.WORD_PREFIX, SearchRank.score("Animal Discovery", q))
        assertEquals(SearchRank.SUBSTRING, SearchRank.score("Nordisc", q))
        assertNull(SearchRank.score("Sports", q))
    }

    @Test
    fun rankMatchesAcrossLayoutAndCase() {
        assertEquals(SearchRank.PREFIX, SearchRank.score("ПЕРВЫЙ КАНАЛ HD", QueryVariants.of("gthdsq")))
        assertEquals(SearchRank.PREFIX, SearchRank.score("Кино ТВ", QueryVariants.of("KINO")))
        assertEquals(SearchRank.EXACT, SearchRank.score("Ёлки", QueryVariants.of("елки")))
    }

    @Test
    fun rankAllowsOneTypoFromFourLettersTwoFromEight() {
        assertEquals(SearchRank.FUZZY, SearchRank.score("Discovery", QueryVariants.of("dsicovery")))
        assertEquals(SearchRank.FUZZY, SearchRank.score("Discovery Channel", QueryVariants.of("discovry")))
        assertEquals(SearchRank.FUZZY, SearchRank.score("National Geographic", QueryVariants.of("natinoal geografic")))
        assertEquals(SearchRank.FUZZY, SearchRank.score("Sport", QueryVariants.of("spot")))
        assertNull(SearchRank.score("Sport", QueryVariants.of("spxt")))
        assertEquals(SearchRank.FUZZY, SearchRank.score("Discovery", QueryVariants.of("dxxcovery")))
        assertNull(SearchRank.score("Discovery", QueryVariants.of("dxxxovery")))
    }

    @Test
    fun rankMultiWordPrefixes() {
        assertEquals(SearchRank.WORD_PREFIX, SearchRank.score("Discovery Channel HD", QueryVariants.of("disc ch")))
        assertEquals(SearchRank.WORD_PREFIX, SearchRank.score("Discovery Channel HD", QueryVariants.of("ch disc")))
    }

    @Test
    fun damerauLevenshtein() {
        assertEquals(0, SearchRank.damerauLevenshtein("abc", "abc"))
        assertEquals(1, SearchRank.damerauLevenshtein("abc", "acb"))
        assertEquals(1, SearchRank.damerauLevenshtein("abc", "abcd"))
        assertEquals(2, SearchRank.damerauLevenshtein("kitten", "sittin"))
        assertEquals(2, SearchRank.damerauLevenshtein("abcdef", "xbcdyf", 1))
    }

    private val alphabets = listOf(
        "الجزيرة الإخبارية", "स्टार प्लस", "স্টার জলসা", "ഏഷ്യാനെറ്റ് ന്യൂസ്", "CCTV-4 中文国际", "NHK総合", "KBS 한국방송", "כאן 11",
        "Матч! Футбол 1", "Новости 24", "Movie Box", "Noticias Telemundo",
    )

    private fun find(q: String): List<String> {
        val v = QueryVariants.of(q)
        return alphabets.filter { SearchRank.score(it, v) != null }
    }

    @Test
    fun keepsLettersOfScriptsWithoutCase() {
        assertEquals("中央电视台 新闻", SearchText.normalize("中央电视台 新闻"))
        assertEquals("स्टार प्लस", SearchText.normalize("स्टार प्लस"))
        assertEquals("nhk総合", SearchText.normalize("NHK総合!"))
        assertEquals("kbs 한국방송", SearchText.normalize("KBS 한국방송"))
    }

    @Test
    fun findsNamesInEveryAlphabet() {
        assertEquals(listOf("الجزيرة الإخبارية"), find("الجزيرة"))
        assertEquals(listOf("الجزيرة الإخبارية"), find("اخبارية"))
        assertEquals(listOf("स्टार प्लस"), find("स्टार"))
        assertEquals(listOf("স্টার জলসা"), find("জলসা"))
        assertEquals(listOf("ഏഷ്യാനെറ്റ് ന്യൂസ്"), find("ന്യൂസ്"))
        assertEquals(listOf("CCTV-4 中文国际"), find("中文"))
        assertEquals(listOf("NHK総合"), find("総合"))
        assertEquals(listOf("KBS 한국방송"), find("한국"))
        assertEquals(listOf("כאן 11"), find("כאן"))
    }

    @Test
    fun readsOtherDigitsAndFullWidthLetters() {
        assertEquals("قناه 24", SearchText.normalize("قناة ٢٤"))
        assertEquals("nhk", SearchText.normalize("ＮＨＫ"))
    }

    @Test
    fun findsWordTypedWithAnotherEnding() {
        assertEquals(listOf("Матч! Футбол 1"), find("футбола"))
        assertEquals(listOf("Новости 24"), find("новостей"))
        assertEquals(listOf("Movie Box"), find("movies"))
        assertEquals(listOf("Noticias Telemundo"), find("noticia"))
        assertEquals("кот", SearchRank.stem("кот"))
    }

    @Test
    fun ftsQueryKeepsIndicVowelSigns() {
        assertEquals("स्टार*", SearchReader.ftsQuery("स्टार"))
    }
}
