package tv.own.owntv.features.kino

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.R
import tv.own.owntv.core.kino.KinoFilms
import tv.own.owntv.core.kino.KinoLook
import tv.own.owntv.core.kino.KinoPick
import tv.own.owntv.core.kino.KinoReader
import tv.own.owntv.core.kino.KinoRowId
import tv.own.owntv.core.kino.KinoTube
import tv.own.owntv.features.title.goneCountry

/** The channels of YouTube in the hall: their cards, their page and the lists of the filters. */
class KinoClipsTest {
    private val russian = Locale.forLanguageTag("ru")
    private val clips = KinoReader.clipsOf("""{"v":[["a","Первый",5,"2026-12"],["b","Второй",5,"2019"]]}""")

    private fun view(count: Int): KinoView {
        val row = KinoFilms(KinoRowId.TUBE, KinoLook.WIDE, clips, tube = KinoTube("t", "Канал", count, clips))
        return KinoView(KinoShow.Empty, KinoPick.None, null, listOf(row))
    }

    @Test
    fun `under a clip stands its month and year, under an old one the year`() {
        assertEquals("декабрь 2026", clipDate("2026-12", "LLLL y 'г'.", russian))
        assertEquals("декабрь 2026", clipDate("2026-12", "LLLL y г.", russian))
        assertEquals("December 2026", clipDate("2026-12", "LLLL y", Locale.ENGLISH))
        assertEquals("2019", clipDate("2019", "LLLL y", russian))
        assertNull(clipDate("", "LLLL y", russian))
    }

    @Test
    fun `the next page is read two screens before the end`() {
        assertFalse(isNearEnd(last = 15, inSight = 16, all = 60))
        assertTrue(isNearEnd(last = 27, inSight = 16, all = 60))
        assertTrue(isNearEnd(last = 5, inSight = 6, all = 6))
    }

    @Test
    fun `the cursor stays on the card of all clips while the channel has more than its row`() {
        assertEquals(listOf("tube-a", "tube-b", ALL_CLIPS), linesOf(view(130), emptyList()).single().keys)
        val whole = linesOf(view(2), emptyList())
        assertEquals("TUBE|t|tube-b", besideGone("TUBE|t|$ALL_CLIPS", linesOf(view(130), emptyList()), whole))
    }

    @Test
    fun `more than seven lines stand in two columns`() {
        assertEquals(1, menuColumns(7))
        assertEquals(2, menuColumns(8))
    }

    @Test
    fun `countries that are no more have names of their own`() {
        assertEquals(R.string.kino_ussr, goneCountry("SU"))
        assertEquals(R.string.kino_east_germany, goneCountry("XG"))
        assertEquals(R.string.kino_czechoslovakia, goneCountry("XC"))
        assertEquals(R.string.kino_yugoslavia, goneCountry("YU"))
        assertNull(goneCountry("FR"))
    }
}
