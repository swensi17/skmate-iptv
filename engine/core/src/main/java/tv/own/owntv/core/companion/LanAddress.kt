package tv.own.owntv.core.companion

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

/**
 * The TV's address in the home network: the one a phone beside it can open. A VPN on the TV has an address too, often of
 * the same private kind, and on old Androids it stands first in the list; a phone never reaches it.
 */
internal object LanAddress {
    enum class Kind { CABLE, WIFI, UNKNOWN, NOT_HOME }

    /** One address of the TV: on which interface, of which kind, and whether the TV itself goes out through it. */
    data class Found(val iface: String, val host: String, val kind: Kind, val main: Boolean = false)

    /** The address for the QR, or null: no home network, only a VPN, a mobile network or an address of the open internet. */
    fun home(context: Context): String? = pick(told(context) + listed())

    /** Cable and Wi-Fi as the system names them, then what the interface's own name says. */
    internal fun pick(all: List<Found>): String? {
        val notHome = all.filter { it.kind == Kind.NOT_HOME }.map { it.iface to it.host }.toSet()
        return all.filter { it.kind != Kind.NOT_HOME && (it.iface to it.host) !in notHome && kindOf(it.iface) != Kind.NOT_HOME && CompanionLink.isPrivateLan(it.host) }
            .minWithOrNull(compareBy({ !it.main }, { it.kind }))?.host
    }

    /** What the interface is by its name. Tunnels, mobile modems, Wi-Fi Direct and the bridges of containers are not home. */
    internal fun kindOf(iface: String): Kind = when {
        NOT_HOME.containsMatchIn(iface) -> Kind.NOT_HOME
        CABLE.containsMatchIn(iface) -> Kind.CABLE
        WIFI.containsMatchIn(iface) -> Kind.WIFI
        else -> Kind.UNKNOWN
    }

    private fun told(context: Context): List<Found> {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return emptyList()
        return runCatching {
            val main = manager.activeNetwork
            @Suppress("DEPRECATION") // The list as it is now; the replacement only tells of changes.
            manager.allNetworks.flatMap { network ->
                val can = manager.getNetworkCapabilities(network)
                val link = manager.getLinkProperties(network)
                if (can == null || link == null) return@flatMap emptyList()
                val name = link.interfaceName.orEmpty()
                val kind = when {
                    // Asked first: a VPN also names the network it runs over.
                    can.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> Kind.NOT_HOME
                    can.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> Kind.CABLE
                    can.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> Kind.WIFI
                    // Some boxes call their cable a mobile network: the interface's name decides.
                    else -> kindOf(name)
                }
                link.linkAddresses.mapNotNull { v4(it.address) }.map { Found(name, it, kind, network == main && kind != Kind.NOT_HOME) }
            }
        }.getOrDefault(emptyList())
    }

    private fun listed(): List<Found> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }.flatMap { iface ->
            val kind = if (iface.isPointToPoint) Kind.NOT_HOME else kindOf(iface.name)
            iface.inetAddresses.toList().mapNotNull(::v4).map { Found(iface.name, it, kind) }
        }
    }.getOrDefault(emptyList())

    private fun v4(address: InetAddress): String? =
        (address as? Inet4Address)?.takeUnless { it.isLoopbackAddress || it.isLinkLocalAddress }?.hostAddress

    private val NOT_HOME = Regex("^(tun|tap|ppp|wg|utun|ipsec|l2tp|pptp|gre|sit|ip6|clat|v4-|rmnet|ccmni|pdp|wwan|p2p|docker|veth|virbr|dummy|lo)", RegexOption.IGNORE_CASE)
    private val CABLE = Regex("^(eth|en|lan)", RegexOption.IGNORE_CASE)
    private val WIFI = Regex("^(wlan|wl|swlan|ap|ath|ra)", RegexOption.IGNORE_CASE)
}
