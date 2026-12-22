package tv.own.owntv.core.metadata

import org.junit.Assert.assertEquals
import org.junit.Test

class TitleNormalizerTest {

    private fun q(raw: String) = TitleNormalizer.normalize(raw).query
    private fun y(raw: String) = TitleNormalizer.normalize(raw).year

    @Test
    fun stripsProviderTagsBracketsAndYear() {
        val n = TitleNormalizer.normalize("EN| The Movie Name (2021) [HD] (MULTI-SUB)")
        assertEquals("The Movie Name", n.query)
        assertEquals(2021, n.year)
    }

    @Test
    fun stripsStackedPrefixesAndQualityMarkers() {
        assertEquals("Gangs of London", q("4K-OSN+ - Gangs of London"))
        assertEquals("The Batman", q("EN| 4K| The Batman WEB-DL x265"))
    }

    @Test
    fun stripsAudioAndReleaseNoise() {
        assertEquals("Lupin", q("Lupin VOSTFR"))
        assertEquals("Intouchables", q("Intouchables TRUEFRENCH HDLight"))
        assertEquals("The Raid", q("The Raid DUBBED AC3 5.1"))
        assertEquals("Old Movie", q("Old Movie HDCAM"))
    }

    @Test
    fun stripsTrailingSeasonEpisodeTails() {
        assertEquals("Breaking Bad", q("Breaking Bad S05"))
        assertEquals("Loki", q("Loki Season 2"))
        assertEquals("Dark", q("Dark Staffel 1"))
        assertEquals("La Casa de Papel", q("La Casa de Papel Temporada 3"))
        assertEquals("The Office", q("The Office S02E04"))
    }

    @Test
    fun stripsTrailingUppercaseLanguageTags() {
        assertEquals("The Crown", q("The Crown FR"))
        assertEquals("Peaky Blinders", q("Peaky Blinders S01 LAT"))
    }

    @Test
    fun preservesRealTitles() {
        assertEquals("MAD MAX - Fury Road", q("MAD MAX - Fury Road"))
        assertEquals("Ocean's 8", q("Ocean's 8"))
        assertEquals("Se7en", q("Se7en"))
        assertEquals("Mission: Impossible", q("Mission: Impossible"))
        // Title-case words that look like tags stay intact.
        assertEquals("Sub Rosa", q("Sub Rosa"))
        // A pure year title keeps its year but never empties the query.
        assertEquals(2012, y("2012"))
    }

    /** The number in a name is not the year it came out, and the poster was looked for by half the title. */
    @Test
    fun keepsTheYearThatIsPartOfTheName() {
        assertEquals("Blade Runner 2049", q("Blade Runner 2049"))
        assertEquals(null, y("Blade Runner 2049"))
        assertEquals("Blade Runner 2049", q("Blade Runner 2049 (2017)"))
        assertEquals(2017, y("Blade Runner 2049 (2017)"))
        assertEquals("1917", q("1917 (2019)"))
        assertEquals("Wonder Woman 1984", q("Wonder Woman 1984 (2020)"))
        assertEquals("2001: A Space Odyssey", q("2001: A Space Odyssey"))
        assertEquals("2012", q("2012"))
    }

    @Test
    fun dropsTheReleaseYearWherever() {
        assertEquals("The Movie", q("The.Movie.2021.1080p.WEB-DL"))
        assertEquals(2021, y("The.Movie.2021.1080p.WEB-DL"))
        assertEquals("The Movie", q("The Movie 2021 FR"))
    }

    @Test
    fun aWordBeforeAColonIsATagOnlyWhenItIsKnown() {
        assertEquals("CSI: Vegas", q("CSI: Vegas"))
        assertEquals("TRON: Legacy", q("TRON: Legacy"))
        assertEquals("The Movie", q("AR: The Movie"))
        assertEquals("The Movie", q("OSN| The Movie"))
    }

    @Test
    fun lettersSetApartByDotsAreOneWord() {
        assertEquals("SWAT", q("S.W.A.T."))
    }

    @Test
    fun seasonTailNeverEmptiesTheQuery() {
        assertEquals("S01E01", q("S01E01"))
    }
}
