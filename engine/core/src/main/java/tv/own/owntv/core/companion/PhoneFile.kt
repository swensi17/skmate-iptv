package tv.own.owntv.core.companion

import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream

/** A playlist file the phone sent through the SkMate service, read out of what was sealed. */
sealed interface PhoneFile {
    /** The list itself, as UTF-8. [name]: what the phone called the playlist, may be empty; [file]: the file's name. */
    class Playlist(val name: String, val file: String, val bytes: ByteArray) : PhoneFile

    /** It came whole and is not a list of channels. */
    data object NotPlaylist : PhoneFile
    data object TooLarge : PhoneFile

    companion object {
        /** The most a list may take unpacked: the phone's page has the same limit. */
        const val MAX_BYTES = 20 * 1024 * 1024
        private const val CHUNK = 64 * 1024
        private val HEAD = "#EXTM3U".toByteArray()
        private val ITEM = "#EXTINF".toByteArray()
        private val SPACE = byteArrayOf(' '.code.toByte(), '\t'.code.toByte(), '\r'.code.toByte(), '\n'.code.toByte())
        private val BOM = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())

        /** `{kind: file, file, name, text}` or, in place of `text`, `gz`: base64url of the list deflated without a header. */
        internal fun of(sent: JSONObject, max: Int = MAX_BYTES): PhoneFile? {
            if (sent.optString("kind") != "file") return null
            val packed = sent.optString("gz")
            val whole = try {
                if (packed.isEmpty()) sent.optString("text").toByteArray() else unpack(java.util.Base64.getUrlDecoder().decode(packed), max)
            } catch (_: IllegalArgumentException) {
                return NotPlaylist
            } catch (_: java.io.IOException) {
                return NotPlaylist
            }
            val bytes = whole?.takeIf { it.size <= max } ?: return TooLarge
            if (!isPlaylist(bytes)) return NotPlaylist
            return Playlist(PlaylistInput.name(sent.optString("name")), PlaylistInput.name(sent.optString("file")), bytes)
        }

        /** Null when there is more than [max] in it: it is counted while it unpacks, never after. */
        private fun unpack(raw: ByteArray, max: Int): ByteArray? {
            val inflater = Inflater(true)
            try {
                val out = ByteArrayOutputStream(raw.size.coerceAtMost(max / 2) * 2)
                val chunk = ByteArray(CHUNK)
                InflaterInputStream(ByteArrayInputStream(raw), inflater).use { input ->
                    while (true) {
                        val n = input.read(chunk)
                        if (n < 0) break
                        if (out.size() + n > max) return null
                        out.write(chunk, 0, n)
                    }
                }
                return out.toByteArray()
            } finally {
                inflater.end()
            }
        }

        private fun isPlaylist(bytes: ByteArray): Boolean {
            var from = if (startsAt(bytes, 0, BOM)) BOM.size else 0
            while (from < bytes.size && bytes[from] in SPACE) from++
            return startsAt(bytes, from, HEAD) || (from..bytes.size - ITEM.size).any { startsAt(bytes, it, ITEM) }
        }

        private fun startsAt(bytes: ByteArray, at: Int, mark: ByteArray): Boolean {
            if (at + mark.size > bytes.size) return false
            for (i in mark.indices) if (bytes[at + i] != mark[i]) return false
            return true
        }
    }
}
