package tv.own.owntv.features.settings

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.R

/** What a settings page says: its name on top, a value or one short phrase under a row, and nothing else. */
class SettingsTextTest {
    private fun source(path: String) = File("src/main/java/tv/own/owntv/features/$path").readText()

    private val russian: Map<String, String> by lazy {
        val files = File("../engine/core/src/main/res/values-ru").listFiles { f -> f.extension == "xml" }.orEmpty()
        files.flatMap { file ->
            Regex("""<string name="(\w+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL).findAll(file.readText())
                .map { it.groupValues[1] to it.groupValues[2].replace(Regex("<.*?>"), "") }
        }.toMap()
    }

    @Test
    fun `the line under a row is one short phrase`() {
        val names = R.string::class.java.fields.associate { it.getInt(null) to it.name }
        val long = SETTING_LINE.mapValues { (_, id) -> russian[names[id]] }
            .filterValues { it == null || it.length > LONGEST_LINE || SENTENCES in it }
        assertEquals(emptyMap<String, String?>(), long)
    }

    @Test
    fun `a row without a line has none in the table either`() {
        assertEquals(emptySet<String>(), SETTING_BARE intersect SETTING_LINE.keys)
    }

    @Test
    fun `only the page's name stands on top`() {
        val stage = source("settings/SettingsStage.kt")
        assertFalse("a popup opened from a page is labelled with its path", "LocalPopupEyebrow" in stage)
        val sheet = stage.substringAfter("fun SettingsSheet(").substringBefore(") { content() }")
        assertEquals("texts above the rows", 1, Regex("""\bText\(|PageHead\(""").findAll(sheet).count())
        val head = stage.substringAfter("internal fun PageHead(").substringBefore("\n}\n")
        assertEquals("the page's name", 1, Regex("""\bText\(""").findAll(head).count())
        assertFalse("the section above the title", "SheetTitle" in stage)
    }

    @Test
    fun `the author of the icons is named among the licences`() {
        assertFalse("480 Design" in source("more/MorePages.kt"))
        val licences = File("../THIRD_PARTY_LICENSES.md").readText()
        assertTrue("Solar" in licences && "480 Design" in licences && "CC-BY-4.0" in licences)
    }

    private companion object {
        val SENTENCES = Regex("[.!?] \\p{Lu}")
        const val LONGEST_LINE = 60
    }
}
