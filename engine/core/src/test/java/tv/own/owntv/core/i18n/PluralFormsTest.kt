package tv.own.owntv.core.i18n

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class PluralFormsTest {
    private fun forms(tag: String, vararg quantities: Int) =
        quantities.map { PluralForms.of(Locale.forLanguageTag(tag), it) }.joinToString(" ")

    @Test fun `most languages have one and other`() {
        for (tag in listOf("de", "es-MX", "it", "tr", "pt-PT")) {
            assertEquals(tag, "other one other other other", forms(tag, 0, 1, 2, 11, 21))
        }
    }

    @Test fun `zero goes with one in French Hindi Bengali and Brazil`() {
        for (tag in listOf("fr", "hi", "bn", "pt", "pt-BR")) assertEquals(tag, "one one other", forms(tag, 0, 1, 2))
    }

    @Test fun `east asian languages have one form`() {
        for (tag in listOf("ja", "ko", "zh-CN", "zh-TW")) assertEquals(tag, "other other", forms(tag, 0, 1))
    }

    @Test fun `polish czech and arabic have more`() {
        assertEquals("many one few many many few many", forms("pl", 0, 1, 2, 5, 12, 22, 112))
        assertEquals("other one few few other other", forms("cs", 0, 1, 2, 4, 5, 22))
        assertEquals("zero one two few few many many other few many", forms("ar", 0, 1, 2, 3, 10, 11, 99, 100, 103, 111))
    }
}
