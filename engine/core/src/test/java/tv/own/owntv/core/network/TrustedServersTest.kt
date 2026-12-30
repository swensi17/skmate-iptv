package tv.own.owntv.core.network

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.Socket
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/** A bad certificate passes for the servers of a playlist the viewer trusted, and for no other. */
class TrustedServersTest {

    private class Checks(private val good: Boolean) : X509TrustManager {
        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = Unit
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
            if (!good) throw CertificateException("Trust anchor for certification path not found.")
        }
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    private val none = MutableStateFlow(emptySet<String>())

    private fun TrustedServers.meets(host: String, good: Boolean = false) =
        trustManager(host, Checks(good)).checkServerTrusted(emptyArray(), "RSA")

    /** The list is read on another thread. */
    private fun TrustedServers.awaitCovers(address: String) {
        val until = System.currentTimeMillis() + 5_000
        while (!covers(address) && System.currentTimeMillis() < until) Thread.sleep(5)
        assertTrue(covers(address))
    }

    @Test
    fun `with no playlist trusted a bad certificate is refused`() {
        val servers = TrustedServers(none)
        assertThrows(CertificateException::class.java) { servers.meets("panel.example") }
        assertFalse(servers.covers("https://panel.example/list.m3u"))
    }

    @Test
    fun `only the trusted playlist's server passes`() {
        val servers = TrustedServers(MutableStateFlow(setOf("panel.example")))
        servers.awaitCovers("https://panel.example/list.m3u")
        servers.meets("panel.example")
        assertTrue(servers.isUnverified("https://PANEL.example:8443/live/1.ts"))
        assertThrows(CertificateException::class.java) { servers.meets("other.example") }
        assertThrows(CertificateException::class.java) { servers.meets("sub.panel.example") }
        assertFalse(servers.covers("http://panel.example/list.m3u"))
    }

    @Test
    fun `a trusted server with a good certificate is not marked`() {
        val servers = TrustedServers(none)
        servers.tryWith("https://panel.example/list.m3u")
        servers.meets("panel.example", good = true)
        assertFalse(servers.isUnverified("https://panel.example/1.ts"))
    }

    @Test
    fun `trust taken back is refused again`() {
        val servers = TrustedServers(none)
        val attempt = servers.tryWith("https://panel.example/list.m3u")
        servers.meets("panel.example")
        servers.endTry(attempt)
        assertThrows(CertificateException::class.java) { servers.meets("panel.example") }
    }

    @Test
    fun `a cancelled try does not end the next one`() {
        val servers = TrustedServers(none)
        val first = servers.tryWith("https://one.example/")
        servers.tryWith("https://two.example/", null, "/storage/list.m3u")
        servers.endTry(first)
        assertTrue(servers.covers("https://two.example/"))
        assertFalse(servers.covers("https://one.example/"))
    }

    @Test
    fun `the app's own servers are always checked`() {
        val servers = TrustedServers(none)
        servers.tryWith("https://raw.githubusercontent.com/a/b/list.m3u", "https://github.com/a", "https://skmate.uz/x")
        listOf("raw.githubusercontent.com", "github.com", "skmate.uz").forEach { host ->
            assertThrows(CertificateException::class.java) { servers.meets(host) }
        }
        servers.tryWith("https://notgithub.com/list.m3u")
        servers.meets("notgithub.com")
    }

    @Test
    fun `a certificate for another name passes only on a trusted server`() {
        val servers = TrustedServers(none)
        servers.tryWith("https://panel.example/")
        val verifier = servers.hostnameVerifier(HostnameVerifier { _, _ -> false })
        val session = SSLContext.getDefault().createSSLEngine().session
        assertTrue(verifier.verify("panel.example", session))
        assertFalse(verifier.verify("other.example", session))
    }

    @Test
    fun `other servers keep the shared factory, a list that cannot be read trusts nobody`() {
        val broken: Flow<Set<String>> = flow { error("no database") }
        val servers = TrustedServers(broken)
        val used = mutableListOf<String>()
        val strict = object : javax.net.ssl.SSLSocketFactory() {
            val socket = Socket()
            override fun getDefaultCipherSuites() = emptyArray<String>()
            override fun getSupportedCipherSuites() = emptyArray<String>()
            override fun createSocket(s: Socket, host: String, port: Int, autoClose: Boolean): Socket { used += host; return socket }
            override fun createSocket(host: String, port: Int): Socket = socket
            override fun createSocket(host: String, port: Int, local: java.net.InetAddress, localPort: Int): Socket = socket
            override fun createSocket(host: java.net.InetAddress, port: Int): Socket = socket
            override fun createSocket(a: java.net.InetAddress, port: Int, local: java.net.InetAddress, localPort: Int): Socket = socket
        }
        val made = servers.socketFactory(strict, Checks(good = false)).createSocket(Socket(), "panel.example", 443, true)
        assertSame(strict.socket, made)
        assertEquals(listOf("panel.example"), used)
    }

    @Test
    fun `an address names its server`() {
        assertEquals("panel.example", TrustedServers.hostOf(" https://user:pass@Panel.example:8443/get.php?x=1 "))
        assertNull(TrustedServers.hostOf("/storage/emulated/0/list.m3u"))
        assertNull(TrustedServers.hostOf("content://media/1"))
    }
}
