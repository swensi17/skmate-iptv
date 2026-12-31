package tv.own.owntv.features.shell

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.R
import tv.own.owntv.features.more.ExtraLine
import tv.own.owntv.features.more.SEARCH_LINE
import tv.own.owntv.features.more.SettingsLines
import tv.own.owntv.features.more.extraOfLine
import tv.own.owntv.features.more.groupOfLine
import tv.own.owntv.features.more.lineOfGroup
import tv.own.owntv.features.more.lineOpens
import tv.own.owntv.features.more.startOfLine
import tv.own.owntv.features.shell.components.PEEK_REST_MS
import tv.own.owntv.features.shell.components.RootRefs
import tv.own.owntv.features.shell.components.SettingsGroup
import tv.own.owntv.features.shell.components.SettingsStart
import tv.own.owntv.features.shell.components.groupPeek
import tv.own.owntv.features.shell.components.partDefs

/** The rows a section shows beside the settings list are the ones its page has, in its order and by its names. */
class SettingsPeekTest {
    private val source = File("src/main/java/tv/own/owntv/features/shell/components/SettingsScreen.kt").readText()

    /** The rows written out in the root list: key, icon and title as the page draws them. */
    private fun rowsOfThePage(): List<Triple<String, String, String>> {
        val from = source.indexOf("val rootItems: List<RootItem>")
        val block = source.substring(from, source.indexOf(").withDeviceMode()", from))
        val removed = source.substringAfter("private val RemovedRootKeys = setOf(").substringBefore("\n)")
        val row = Regex(
            """(?:RootRow\(\s*(?:"([a-z_0-9]+)"|tabRowKey\(SettingsTab\.(\w+)\))|tabRow\(\s*SettingsTab\.(\w+))""" +
                """.*?OwnTVIcon\.(\w+).*?(?:title = stringResource\(|, )R\.string\.(\w+)""",
            RegexOption.DOT_MATCHES_ALL,
        )
        return row.findAll(block).map { m ->
            // The key is written out, or stands behind the name of a tab in one of two ways.
            val (key, tab, short) = m.destructured
            Triple(key.ifEmpty { "tab_" + tab.ifEmpty { short } }, m.groupValues[4], m.groupValues[5])
        }.filter { "\"${it.first}\"" !in removed }.toList()
    }

    @Test
    fun `every row of the page is named beside the list`() {
        val rows = rowsOfThePage()
        assertTrue("could not read the root rows", rows.size > 40)
        val refs = RootRefs.associateBy { it.key }
        assertEquals(emptyList<String>(), rows.map { it.first }.filterNot { it in refs })
        assertEquals(rows.map { it.first }, RootRefs.map { it.key }.filter { key -> rows.any { it.first == key } })
        rows.forEach { (key, icon, title) ->
            assertEquals(key, icon, refs.getValue(key).icon.name)
            assertEquals(key, R.string::class.java.getField(title).getInt(null), refs.getValue(key).title)
        }
    }

    @Test
    fun `every row named beside the list is on the page`() {
        val gone = RootRefs.map { it.key }.filter { key ->
            "\"$key\"" !in source && "SettingsTab.${key.removePrefix("tab_")}" !in source
        }
        assertEquals(emptyList<String>(), gone)
        assertEquals(RootRefs.size, RootRefs.map { it.key }.toSet().size)
    }

    @Test
    fun `a section names its parts and leaves out what is not there`() {
        SettingsGroup.entries.filter { it != SettingsGroup.PROFILE && it != SettingsGroup.QUICK }.forEach {
            assertTrue(it.name, groupPeek(it, emptyList()) { true }.any { row -> row.icon != null })
        }
        val looks = groupPeek(SettingsGroup.APPEARANCE, emptyList()) { true }
        val parts = looks.filter { it.icon == null }.map { it.title }
        assertEquals(partDefs(SettingsGroup.APPEARANCE).map { it.titleRes }, parts)
        val rows = groupPeek(SettingsGroup.APP, emptyList()) { it != "device_mode" }.map { it.title }
        assertFalse(R.string.settings_device_mode in rows)
        assertEquals(emptyList<Int>(), groupPeek(SettingsGroup.APP, emptyList()) { false }.map { it.title })
    }

    @Test
    fun `quick settings name what is pinned, in that order`() {
        val rows = groupPeek(SettingsGroup.QUICK, listOf("vp_hw", "theme", "no such row")) { true }.map { it.title }
        assertEquals(listOf(R.string.settings_hardware_decoding, R.string.settings_theme), rows)
    }

    @Test
    fun `a line of the list opens its own page`() {
        assertEquals(1 + SettingsGroup.entries.size + ExtraLine.entries.size, SettingsLines.size)
        assertEquals(SettingsStart(null, true), startOfLine(SEARCH_LINE))
        SettingsGroup.entries.forEach {
            val line = lineOfGroup(it.ordinal)
            assertEquals(it.ordinal, groupOfLine(line))
            assertEquals(SettingsStart(it.ordinal, false), startOfLine(line))
            assertEquals(it.shortRes, SettingsLines[line].title)
        }
        val extras = SettingsLines.indices.filter { extraOfLine(it) != null }
        assertEquals(ExtraLine.entries, extras.map { extraOfLine(it) })
        extras.forEach { assertNull(startOfLine(it)) }
        assertEquals(listOf(ExtraLine.PROFILE, ExtraLine.EXIT), extras.filterNot(::lineOpens).map { extraOfLine(it) })
    }

    @Test
    fun `a held key shows no rows on its way`() {
        val fastestRepeatOfARemote = 110L
        assertTrue(PEEK_REST_MS > fastestRepeatOfARemote)
    }
}
