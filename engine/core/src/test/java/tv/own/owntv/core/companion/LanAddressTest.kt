package tv.own.owntv.core.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.companion.LanAddress.Found
import tv.own.owntv.core.companion.LanAddress.Kind

/** Which of the TV's addresses goes into the QR. */
class LanAddressTest {
    private fun named(iface: String, host: String, main: Boolean = false) = Found(iface, host, LanAddress.kindOf(iface), main)

    @Test
    fun `a vpn never stands in for the home network`() {
        assertEquals("192.168.1.20", LanAddress.pick(listOf(named("tun0", "10.8.0.2"), named("wlan0", "192.168.1.20"))))
        assertEquals("192.168.1.20", LanAddress.pick(listOf(named("ppp0", "10.0.0.5"), named("wg0", "10.7.0.2"), named("eth0", "192.168.1.20"))))
        assertNull(LanAddress.pick(listOf(named("tun0", "192.168.50.2"))))
    }

    @Test
    fun `what the system calls a vpn is one whatever its name`() {
        val all = listOf(Found("eth7", "10.9.0.2", Kind.NOT_HOME, main = true), named("eth7", "10.9.0.2"), named("wlan0", "192.168.0.4"))
        assertEquals("192.168.0.4", LanAddress.pick(all))
        assertNull(LanAddress.pick(all.take(2)))
    }

    @Test
    fun `the network in use goes first, then cable, then wifi`() {
        val both = listOf(named("wlan0", "192.168.0.4"), named("eth0", "192.168.0.5"))
        assertEquals("192.168.0.5", LanAddress.pick(both))
        assertEquals("192.168.0.4", LanAddress.pick(both + Found("wlan0", "192.168.0.4", Kind.WIFI, main = true)))
    }

    @Test
    fun `mobile networks, wifi direct and open addresses are not home`() {
        assertNull(LanAddress.pick(listOf(named("rmnet0", "10.20.30.40"), named("p2p-wlan0-0", "192.168.49.1"), named("eth0", "8.8.8.8"), named("wlan0", "100.64.0.3"))))
        assertNull(LanAddress.pick(emptyList()))
    }

    @Test
    fun `an unknown name with a home address will do`() {
        assertEquals("172.16.4.4", LanAddress.pick(listOf(named("mlan0", "172.16.4.4"))))
    }
}
