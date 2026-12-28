package tv.own.owntv.core.epg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What may be written down as a channel's own logo, and what of it can be shown on this device. */
class OwnLogoTest {

    private val file = "0123456789abcdef0123456789abcdef.png"

    @Test
    fun `a link, the guide and a kept picture are logos, anything else is not`() {
        listOf("http://x/1.png", "HTTPS://x/1.png", OwnLogo.GUIDE, OwnLogo.saved(file)).forEach { assertTrue(it, OwnLogo.isKnown(it)) }
        listOf("", "logo", "file:///sdcard/a.png", "content://media/1").forEach { assertFalse(it, OwnLogo.isKnown(it)) }
    }

    @Test
    fun `a name that leaves the folder of pictures is refused`() {
        assertEquals(file, OwnLogo.fileOf(OwnLogo.saved(file)))
        assertNull(OwnLogo.fileOf("saved:../databases/own.db"))
        assertNull(OwnLogo.fileOf("saved:/etc/hosts.png"))
    }

    @Test
    fun `a picture this device does not have is no logo`() {
        val logos = mapOf("a" to OwnLogo.saved(file), "b" to OwnLogo.saved("ffffffffffffffff.png"), "c" to "http://x/1.png", "d" to OwnLogo.GUIDE)
        assertEquals(
            mapOf("a" to "file:///logos/$file", "c" to "http://x/1.png", "d" to OwnLogo.GUIDE),
            OwnLogo.shown(logos, setOf(file)) { "file:///logos/$it" },
        )
    }
}
