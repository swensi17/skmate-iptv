package tv.own.owntv.core.update

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class InstallAttemptTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val info = UpdateManager.UpdateInfo("2.9.35", "### что нового", "https://github.com/a.apk", "ab")

    private fun presses(count: Int, allowed: (Int) -> Boolean): List<InstallWay> {
        var attempt = InstallAttempt("2.9.35")
        return List(count) { press ->
            attempt.next(allowed(press)).also { attempt = attempt.after(it, now = press.toLong()) }
        }
    }

    @Test
    fun `an allowed app goes straight to the installer`() {
        assertEquals(listOf(InstallWay.INSTALLER, InstallWay.SESSION, InstallWay.INSTALLER), presses(3) { true })
    }

    @Test
    fun `the settings are opened once, though the system goes on saying no`() {
        val ways = presses(6) { false }
        assertEquals(InstallWay.SETTINGS, ways.first())
        assertEquals(1, ways.count { it == InstallWay.SETTINGS })
        assertTrue(ways.drop(1).all { it == InstallWay.SESSION })
    }

    @Test
    fun `switched on in the settings, the installer comes next`() {
        assertEquals(listOf(InstallWay.SETTINGS, InstallWay.INSTALLER), presses(2) { it > 0 })
    }

    @Test
    fun `a new run of the app remembers the way back from the settings`() {
        val file = File(folder.root, "attempt.json")
        InstallAttempts(file).run { keep(of("2.9.35").after(InstallWay.SETTINGS, now = 1_000), info) }
        val anew = InstallAttempts(file)
        assertEquals(info, anew.waiting(now = 60_000))
        assertNull("much later", anew.waiting(now = 60L * 60 * 1000))
        assertEquals(InstallWay.SESSION, anew.of("2.9.35").next(allowed = false))
        assertEquals("another version", InstallWay.SETTINGS, anew.of("2.9.36").next(allowed = false))
    }

    @Test
    fun `it waits for one return only`() {
        val attempts = InstallAttempts(File(folder.root, "attempt.json"))
        val sent = attempts.of("2.9.35").after(InstallWay.SETTINGS, now = 0)
        attempts.keep(sent.after(sent.next(allowed = true), now = 1), info)
        assertNull(attempts.waiting(now = 2))
        attempts.forget()
        assertFalse(attempts.of("2.9.35").sentToSettings)
    }

    @Test
    fun `a place that cannot be written still sends to the settings once`() {
        val attempts = InstallAttempts(File(folder.root, "none/attempt.json"))
        attempts.keep(attempts.of("2.9.35").after(InstallWay.SETTINGS, now = 0), info)
        assertEquals(InstallWay.SESSION, attempts.of("2.9.35").next(allowed = false))
    }
}
