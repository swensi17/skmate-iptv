package tv.own.owntv.features.shell.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RollingLettersTest {

    @Test
    fun `plain letters and digits roll one by one`() {
        listOf("14:07", "2:07 PM", "пт, 25 дек.", "-12° Phoenix", "12月25日", "")
            .forEach { assertTrue(it, standsLetterByLetter(it)) }
    }

    @Test
    fun `text that joins or reads from the right is drawn whole`() {
        // The Arabic clock stood back to front, and the Malayalam date fell apart into bare signs.
        listOf("٢:٠٧ م", "الجمعة، ٢٥ ديسمبر", "ഡിസം 25, വെള്ളി", "शुक्र", "শুক্র", "e\u0301")
            .forEach { assertFalse(it, standsLetterByLetter(it)) }
    }
}
