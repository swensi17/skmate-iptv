package tv.own.owntv.features.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class DnsServerTest {

    @Test
    fun `an address alone uses the usual port`() {
        assertEquals(Triple("1.1.1.1", 53, ""), dnsServerOf("1.1.1.1"))
    }

    @Test
    fun `a port typed after the address is the one asked`() {
        assertEquals(Triple("1.2.3.4", 5353, ""), dnsServerOf("1.2.3.4:5353"))
        assertEquals(Triple("dns.example", 53, ""), dnsServerOf("dns.example:abc"))
    }

    @Test
    fun `a secure address is kept whole`() {
        assertEquals(Triple("", 53, "https://dns.example/dns-query"), dnsServerOf("https://dns.example/dns-query"))
    }

    @Test
    fun `an ipv6 address is not cut at its colons`() {
        assertEquals(Triple("2606:4700::1111", 53, ""), dnsServerOf("2606:4700::1111"))
    }
}
