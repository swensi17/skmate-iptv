package tv.own.owntv.core.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EpgTextTest {
    @Test
    fun `escaped line breaks become real ones`() {
        assertEquals(
            "Czechia vs England\nAt 29-9-2026, MECCA 21:45\nUEFA Nations League",
            EpgText.clean("""Czechia vs England\r\nAt 29-9-2026, MECCA 21:45\r\nUEFA Nations League\r\n"""),
        )
    }

    @Test
    fun `lone escaped n and r count too, and a run is one break`() {
        assertEquals("One\nTwo\nThree", EpgText.clean("""One\nTwo\r\r\nThree"""))
    }

    @Test
    fun `an escaped tab is a space and spaces collapse`() {
        assertEquals("Sport News", EpgText.clean("""Sport\t  News"""))
    }

    @Test
    fun `ordinary text is left alone`() {
        assertEquals("A sharp-witted idealist makes a wish.", EpgText.clean("A sharp-witted idealist makes a wish."))
    }

    @Test
    fun `nothing left means no synopsis`() {
        assertNull(EpgText.clean("""\r\n"""))
        assertNull(EpgText.clean(null))
    }

    /** The rules as they were when each ran on every text. */
    private fun allRules(text: String): String? = text
        .replace(Regex("[\\x{2190}-\\x{21FF}\\x{2300}-\\x{23FF}\\x{25A0}-\\x{27BF}\\x{2B00}-\\x{2BFF}\\x{1F000}-\\x{1FAFF}\\x{FE0F}\\x{200D}]"), "")
        .replace(Regex("""(\\r\\n|\\n|\\r)+"""), "\n")
        .replace("\\t", " ")
        .replace(Regex("""[ \t]{2,}"""), " ")
        .lines().joinToString("\n") { it.trim() }
        .trim()
        .takeIf { it.isNotEmpty() }

    @Test
    fun `skipping the rules without work changes no text`() {
        val pieces = listOf(
            "a", "Кино", " ", "  ", "\t", "\n", "\r\n", "\r", "\\r\\n", "\\n", "\\t", "\\", "\u2192", "\u2600", "\uD83D\uDE00", "\uFE0F", "\u200D",
            "\u2014", "\u00A0", "\uD835\uDD38", ".",
        )
        val random = java.util.Random(7)
        repeat(20_000) {
            val text = (0..random.nextInt(8)).joinToString("") { pieces[random.nextInt(pieces.size)] }
            assertEquals(text, allRules(text), EpgText.clean(text))
        }
    }
}
