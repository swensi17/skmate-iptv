package tv.own.owntv.core.companion

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Collections

/**
 * Helpers for the Remote (companion) flow: discovering the device's LAN address and rendering the
 * URL the remote device opens as a scannable QR code.
 *
 * No QR ever carries the PIN. The one of a phone's window carries a one-time key after the `#` ([LanServer]).
 */
object CompanionLink {

    /** Default listener port. High, unprivileged, and unlikely to collide with common services. */
    const val DEFAULT_PORT = 8089

    /**
     * `http://<lan-ip>:<port>/` the remote device can open. Prefers an RFC1918 private address (the usual
     * home Wi-Fi range); falls back to any other non-loopback IPv4, then to 127.0.0.1 as a last resort.
     */
    fun lanUrl(port: Int): String {
        val host = lanHosts().firstOrNull(::isPrivateLan) ?: lanHosts().firstOrNull() ?: "127.0.0.1"
        return "http://$host:$port/"
    }

    /** The candidate URLs to show on the TV (preferred first). Public so callers can list alternates. */
    fun lanUrls(port: Int): List<String> {
        val hosts = lanHosts().sortedByDescending(::isPrivateLan).ifEmpty { listOf("127.0.0.1") }
        return hosts.map { "http://$it:$port/" }
    }

    /** Up, non-loopback, non-link-local IPv4 addresses of the device. Public for testing. */
    fun lanHosts(): List<String> {
        val out = ArrayList<String>()
        val interfaces = runCatching { Collections.list(NetworkInterface.getNetworkInterfaces()) }.getOrNull().orEmpty()
        interfaces.forEach { iface ->
            if (runCatching { !iface.isUp || iface.isLoopback || iface.isVirtual || iface.isPointToPoint }.getOrDefault(true)) return@forEach
            // A VPN's address looks like a home one, and nobody beside this device can open it.
            if (LanAddress.kindOf(iface.name) == LanAddress.Kind.NOT_HOME) return@forEach
            Collections.list(iface.inetAddresses)
                .filterIsInstance<Inet4Address>()
                .forEach { address ->
                    if (address.isLoopbackAddress || address.isLinkLocalAddress) return@forEach
                    address.hostAddress?.takeIf { it.isNotBlank() }?.let(out::add)
                }
        }
        return out.distinct()
    }

    /** The sk mark drawn in the middle of every QR the app shows; set once at start (it lives in the app's resources). */
    @Volatile var mark: Bitmap? = null

    /**
     * Render [url] as a square QR [Bitmap]; null if encoding fails (the screen then shows the address only).
     * With [mark]: error correction H (up to 30 % of the code can be rebuilt); the modules whose centre falls in a
     * rounded square of about a quarter of the side in the middle are left out whole, nothing is drawn over the code,
     * and the mark sits in that space. A phone reads it even when small.
     */
    fun renderQr(url: String, sizePx: Int = 512, mark: Bitmap? = this.mark): Bitmap? = runCatching {
        val level = if (mark != null) ErrorCorrectionLevel.H else ErrorCorrectionLevel.M
        val code = com.google.zxing.qrcode.encoder.Encoder.encode(url, level, mapOf(EncodeHintType.CHARACTER_SET to "UTF-8"))
        val m = code.matrix
        val n = m.width
        val cell = (sizePx / (n + 2 * QR_MARGIN)).coerceAtLeast(1)
        val side = cell * (n + 2 * QR_MARGIN)
        val bmp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val ink = android.graphics.Paint().apply { color = Color.BLACK }
        // The space for the mark, in modules: as many as n is odd or even, so it sits on the very middle.
        val hole = if (mark == null) 0 else Math.round(n * MARK_SHARE).let { if ((it - n) % 2 == 0) it else it + 1 }
        val half = hole / 2f
        val corner = half * MARK_CORNER
        for (y in 0 until n) for (x in 0 until n) {
            if (m.get(x, y).toInt() != 1) continue
            if (hole > 0 && inRoundedSquare(x + 0.5f - n / 2f, y + 0.5f - n / 2f, half, corner)) continue
            val l = ((x + QR_MARGIN) * cell).toFloat()
            val t = ((y + QR_MARGIN) * cell).toFloat()
            canvas.drawRect(l, t, l + cell, t + cell, ink)
        }
        if (mark != null) {
            val c = side / 2f
            val w = hole * cell * MARK_IN_SPACE
            val h = w * mark.height / mark.width
            val dst = android.graphics.RectF(c - w / 2f, c - h / 2f, c + w / 2f, c + h / 2f)
            canvas.drawBitmap(mark, null, dst, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
        }
        bmp
    }.getOrNull()

    /** Whether (dx, dy) from the centre lies in a square of half-side [half] with corners rounded by [r]. */
    private fun inRoundedSquare(dx: Float, dy: Float, half: Float, r: Float): Boolean {
        val ax = kotlin.math.abs(dx)
        val ay = kotlin.math.abs(dy)
        if (ax > half || ay > half) return false
        val cx = ax - (half - r)
        val cy = ay - (half - r)
        return cx <= 0f || cy <= 0f || cx * cx + cy * cy <= r * r
    }

    private const val QR_MARGIN = 1
    private const val MARK_SHARE = 0.26f
    private const val MARK_CORNER = 0.66f
    private const val MARK_IN_SPACE = 0.78f

    /** RFC1918 private IPv4 ranges (10/8, 192.168/16, 172.16–31/12). Public for testing. */
    fun isPrivateLan(host: String): Boolean =
        host.startsWith("10.") ||
            host.startsWith("192.168.") ||
            (host.startsWith("172.") && host.split('.').getOrNull(1)?.toIntOrNull()?.let { it in 16..31 } == true)
}
