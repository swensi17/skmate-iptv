package tv.own.owntv.features.title

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.R

class TitleUiTest {
    @Test
    fun `the words of a clip's site stand over the buttons, long ones under them too`() {
        val short = TitleUi("Clip", plot = "Words", isTold = true, countries = listOf("A"), cameOut = "Channel, 2026")
        assertEquals("Words", short.brief)
        assertEquals("Channel, 2026", short.origin)
        assertFalse(short.hasDetails)
        assertTrue(short.copy(plot = "a".repeat(231)).hasDetails)
        assertNull("a film's plot has its own place", TitleUi("Film", plot = "Words").brief)
    }

    @Test
    fun `a title nobody knows more of has no lines and no details`() {
        val ui = TitleUi("Film")
        assertEquals("", ui.origin)
        assertTrue(ui.facts.isEmpty())
        assertTrue(ui.lists.isEmpty())
        assertFalse(ui.hasDetails)
    }

    @Test
    fun `the line over the name has the year and the first country`() {
        assertEquals("2010, A", TitleUi("Film", year = 2010, countries = listOf("A", "B")).origin)
        assertEquals("A", TitleUi("Film", countries = listOf("A")).origin)
    }

    @Test
    fun `only the lists that have something get a button`() {
        val ui = TitleUi("Film", genres = listOf("Action"), tags = listOf("a", "b"))
        assertEquals(listOf(R.string.title_genre, R.string.title_tags), ui.lists.map { it.first })
        assertTrue(ui.hasDetails)
    }

    @Test
    fun `status is said in our words`() {
        assertEquals(R.string.title_released, titleStatus("Released", series = false, aired = true))
        assertEquals(R.string.title_soon, titleStatus("Post Production", series = false, aired = false))
        assertEquals(R.string.title_on_air, titleStatus("Returning Series", series = true, aired = true))
        assertEquals(R.string.title_on_air, titleStatus("In Production", series = true, aired = true))
        assertNull(titleStatus("Rumored", series = false, aired = false))
        assertNull(titleStatus(null, series = false, aired = true))
    }

    @Test
    fun `money and countries are the reader's own`() {
        assertEquals("$400,000,000", dollars(400_000_000, Locale.US))
        assertEquals("France", countryName("FR", Locale.ENGLISH))
        assertEquals("Франция", countryName("FR", Locale.forLanguageTag("ru")))
    }

    @Test
    fun `a tagline loses the quotes around it and keeps those inside`() {
        assertEquals("Часть путешествия", unquoted(" «Часть путешествия» "))
        assertEquals("Say \"hello\" to him", unquoted("Say \"hello\" to him"))
    }

    @Test
    fun `genres of a show are written like those of a film`() {
        assertEquals("НФ и фэнтези", inLine("НФ и Фэнтези"))
        assertEquals("боевик и приключения", inLine("Боевик и Приключения"))
        assertEquals("Komödie", inLine("Komödie"))
    }

    @Test
    fun `letters stand in for a photo`() {
        assertEquals("CM", initials("Cillian Murphy"))
        assertEquals("Z", initials("zendaya"))
        assertEquals("", initials(""))
    }

    @Test
    fun `the veil is whole at the start and at the foot and thin over the picture`() {
        assertEquals(1f, Shade.Wide.at(0f, 0.3f), 0.001f)
        assertEquals(1f, Shade.Wide.at(0.9f, 1f), 0.001f)
        assertTrue(Shade.Wide.at(0.9f, 0.2f) < 0.3f)
        assertTrue(Shade.Tall.at(0.1f, 0.2f) < 0.2f)
        // The clock's corner is covered in the light theme, the middle of the picture is as it was.
        assertTrue(Shade.WideLight.at(0.8f, 0.1f) > 0.85f)
        assertEquals(Shade.Wide.at(0.8f, 0.5f), Shade.WideLight.at(0.8f, 0.5f), 0.001f)
    }
}
