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
 * The QR encodes the **plain URL only** — never the PIN. The PIN is shown on the TV and typed on the
 * remote device's gate page, so a photographed/forwarded QR alone can't push a source.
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
            if (runCatching { !iface.isUp || iface.isLoopback || iface.isVirtual }.getOrDefault(true)) return@forEach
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
     * With [mark]: error correction H (up to 30 % of the code can be rebuilt), a clear square of an odd number of
     * modules, about a quarter of the side, in the very middle, and in it the mark on a dark rounded plate with half a
     * module of white around it. A phone reads it even when the code is small.
     */
    fun renderQr(url: String, sizePx: Int = 512, mark: Bitmap? = this.mark): Bitmap? = runCatching {
        val level = if (mark != null) ErrorCorrectionLevel.H else ErrorCorrectionLevel.M
        val code = com.google.zxing.qrcode.encoder.Encoder.encode(url, level, mapOf(EncodeHintType.CHARACTER_SET to "UTF-8"))
        val m = code.matrix
        val n = m.width
        val total = n + 2 * QR_MARGIN
        val cell = (sizePx / total).coerceAtLeast(1)
        val side = cell * total
        val bmp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val ink = android.graphics.Paint().apply { color = Color.BLACK }
        // The cleared square: odd, so it sits exactly on the middle module.
        val hole = if (mark == null) 0 else ((n * MARK_SHARE).toInt() or 1)
        val from = (n - hole) / 2
        val to = from + hole
        for (y in 0 until n) for (x in 0 until n) {
            if (m.get(x, y).toInt() != 1) continue
            if (x in from until to && y in from until to) continue
            val l = ((x + QR_MARGIN) * cell).toFloat()
            val t = ((y + QR_MARGIN) * cell).toFloat()
            canvas.drawRect(l, t, l + cell, t + cell, ink)
        }
        if (mark != null) {
            val pad = cell / 2f
            val l = (from + QR_MARGIN) * cell + pad
            val t = l
            val plate = hole * cell - 2 * pad
            val r = plate * PLATE_RADIUS
            canvas.drawRoundRect(l, t, l + plate, t + plate, r, r, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = PLATE })
            val w = plate * MARK_IN_PLATE
            val h = w * mark.height / mark.width
            val dst = android.graphics.RectF(l + (plate - w) / 2f, t + (plate - h) / 2f, l + (plate + w) / 2f, t + (plate + h) / 2f)
            canvas.drawBitmap(mark, null, dst, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
        }
        bmp
    }.getOrNull()

    private const val QR_MARGIN = 1
    private const val MARK_SHARE = 0.26f
    private const val PLATE_RADIUS = 0.24f
    private const val MARK_IN_PLATE = 0.68f
    private const val PLATE = 0xFF16181D.toInt()

    /** RFC1918 private IPv4 ranges (10/8, 192.168/16, 172.16–31/12). Public for testing. */
    fun isPrivateLan(host: String): Boolean =
        host.startsWith("10.") ||
            host.startsWith("192.168.") ||
            (host.startsWith("172.") && host.split('.').getOrNull(1)?.toIntOrNull()?.let { it in 16..31 } == true)
}
