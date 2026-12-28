package tv.own.owntv.core.epg

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Logos of a folder go to the channels called the same, compared as the guide matcher compares names. */
class LogoFolderTest {

    private fun folder(vararg files: String) = LogoFolder("/logos", files.map { FolderLogo(it, it) })

    @Test
    fun `the quality, the case, spaces and signs do not count`() {
        val logos = folder("россия 1", "Discovery_Channel", "ТНТ4", "Viasat-History")
        assertEquals("россия 1", logos.find("Россия 1 HD"))
        assertEquals("россия 1", logos.find("РОССИЯ-1 4K"))
        assertEquals("Discovery_Channel", logos.find("Discovery Channel FHD"))
        assertEquals("ТНТ4", logos.find("тнт 4"))
        assertEquals("Viasat-History", logos.find("viasat history"))
    }

    @Test
    fun `the file called exactly as the channel goes first, then the plain one`() {
        val logos = folder("НТВ UHD", "НТВ HD", "НТВ")
        assertEquals("НТВ HD", logos.find("нтв hd"))
        assertEquals("НТВ", logos.find("НТВ FHD"))
    }

    @Test
    fun `a shifted channel takes its own file, then the plain one`() {
        assertEquals("СТС +2", folder("СТС", "СТС +2").find("СТС HD +2"))
        assertEquals("СТС", folder("СТС", "СТС +2").find("СТС HD +4"))
        assertEquals("СТС", folder("СТС", "СТС +2").find("СТС HD"))
    }

    @Test
    fun `another number is another channel`() {
        assertNull(folder("Матч Футбол 1").find("Матч Футбол 2"))
        assertNull(folder("Россия 1").find("Россия"))
    }

    @Test
    fun `an empty folder and a nameless channel have no logo`() {
        assertNull(LogoFolder.NONE.find("НТВ"))
        assertNull(folder("НТВ").find(" "))
    }

    @Test
    fun `a name of quality words alone stands as written`() {
        val logos = folder("HD", "4K")
        assertEquals("HD", logos.find("hd"))
        assertNull(logos.find("FHD"))
    }

    @Test
    fun `similar logos come first and the whole list follows`() = runBlocking {
        val pick = folder("Звезда", "НТВ Сериал", "НТВ", "Пятница").pick(listOf("НТВ HD"), "")
        assertEquals("НТВ", pick.similar.first().displayName)
        assertEquals(listOf("Звезда", "НТВ", "НТВ Сериал", "Пятница"), pick.others.map { it.displayName })
    }

    @Test
    fun `the search leaves the names that answer it`() = runBlocking {
        val pick = folder("Звезда", "НТВ Сериал", "НТВ").pick(listOf("Звезда"), "сери")
        assertEquals(listOf("НТВ Сериал"), (pick.similar + pick.others).map { it.displayName })
    }

    @Test
    fun `only pictures are logos`() {
        assertTrue(LogoFolder.isPicture("НТВ.PNG"))
        assertTrue(LogoFolder.isPicture("a.b.webp"))
        listOf("logos.zip", "png", ".hidden.png", "list.txt").forEach { assertFalse(it, LogoFolder.isPicture(it)) }
    }

    @Test
    fun `a folder of thousands is read quickly`() {
        val logos = LogoFolder("/logos", List(20_000) { FolderLogo("Канал $it", "$it") })
        assertEquals("15000", logos.find("канал 15000 HD"))
    }
}
