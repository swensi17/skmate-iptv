package tv.own.owntv.core.network

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.InetAddress
import java.net.Socket
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.X509TrustManager

/**
 * The servers whose bad certificate the viewer accepted, playlist by playlist. Every connection is still checked
 * first; only a server on this list may go on after its check has failed. Nothing is on it until the viewer puts a
 * playlist there, and the app's own servers ([OWN_SERVERS]) never get there.
 */
class TrustedServers(hosts: Flow<Set<String>>) {

    @Volatile private var kept: Set<String> = emptySet()

    /** The servers of a playlist being added now: it has no row of its own to be marked yet. */
    @Volatile private var trying: Set<String> = emptySet()

    /** Servers that did fail their check since the start: a player that cannot skip it need not try them. */
    private val failed: MutableSet<String> = Collections.synchronizedSet(HashSet<String>())

    private val firstRead = FirstRead("trusted servers")

    init {
        hosts.catch { emit(emptySet()) }
            .onEach { kept = it; firstRead.arrived() }
            .launchIn(CoroutineScope(SupervisorJob() + Dispatchers.IO))
    }

    /** Lets the servers of [addresses] through until [endTry] is given the result back. */
    fun tryWith(vararg addresses: String?): Set<String> =
        addresses.mapNotNullTo(HashSet<String>()) { address -> address?.let(::hostOf) }.also { trying = it }

    /** Ends one try and no other: a cancelled import must not take the next one's servers away. */
    fun endTry(started: Set<String>) {
        if (trying === started) trying = emptySet()
    }

    /** The https server of [address] is on the list. Does not wait, so the interface thread may ask. */
    fun covers(address: String): Boolean =
        address.startsWith("https://", ignoreCase = true) && hostOf(address)?.let(::allows) == true

    /** [covers], and its certificate did turn out to be bad. */
    fun isUnverified(address: String): Boolean = covers(address) && hostOf(address) in failed

    private fun allows(host: String): Boolean = !isOwnServer(host) && (host in kept || host in trying)

    /** Checks as [strict] does; a chain it refuses passes only for a [host] on the list. */
    internal fun trustManager(host: String, strict: X509TrustManager): X509TrustManager = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) =
            strict.checkClientTrusted(chain, authType)

        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
            try {
                strict.checkServerTrusted(chain, authType)
            } catch (e: CertificateException) {
                if (!allows(host)) throw e
                failed += host
            }
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> = strict.acceptedIssuers
    }

    /** A certificate issued for another name passes only for a server on the list. */
    fun hostnameVerifier(strict: HostnameVerifier) = HostnameVerifier { host, session ->
        strict.verify(host, session) || allows(host).also { if (it) failed += host }
    }

    /**
     * [strict] for every server but those on the list. OkHttp names the server when it asks for a socket, and a
     * listed one gets a TLS context of its own, so no session of it is ever shared with a checked connection.
     */
    fun socketFactory(strict: SSLSocketFactory, checks: X509TrustManager): SSLSocketFactory = object : SSLSocketFactory() {
        private val own = ConcurrentHashMap<String, SSLSocketFactory>()

        private fun of(host: String?): SSLSocketFactory {
            firstRead.await()
            if (host == null || !allows(host)) return strict
            return own.getOrPut(host) {
                SSLContext.getInstance("TLS").apply { init(null, arrayOf(trustManager(host, checks)), null) }.socketFactory
            }
        }

        override fun getDefaultCipherSuites(): Array<String> = strict.defaultCipherSuites
        override fun getSupportedCipherSuites(): Array<String> = strict.supportedCipherSuites
        override fun createSocket(): Socket = strict.createSocket()
        override fun createSocket(s: Socket, host: String, port: Int, autoClose: Boolean): Socket =
            of(host).createSocket(s, host, port, autoClose)
        override fun createSocket(host: String, port: Int): Socket = of(host).createSocket(host, port)
        override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket =
            of(host).createSocket(host, port, localHost, localPort)
        override fun createSocket(host: InetAddress, port: Int): Socket = strict.createSocket(host, port)
        override fun createSocket(address: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket =
            strict.createSocket(address, port, localAddress, localPort)
    }

    companion object {
        /** Updates and the player's libraries come from these: a playlist kept there does not loosen them. */
        private val OWN_SERVERS = listOf("github.com", "githubusercontent.com", "skmate.uz")

        private fun isOwnServer(host: String) = OWN_SERVERS.any { host == it || host.endsWith(".$it") }

        /** The server an address names, as OkHttp spells it; null for a file or a broken address. */
        fun hostOf(address: String): String? = address.trim().toHttpUrlOrNull()?.host
    }
}
