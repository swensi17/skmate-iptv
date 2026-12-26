package tv.own.owntv.core.companion

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PickedPlaylistTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val list = "#EXTM3U\n#EXTINF:-1,Первый канал\nhttp://example.com/1.m3u8\n"
    private val target get() = File(folder.root, "lists/kept.m3u")

    private fun keep(bytes: ByteArray): Boolean = runBlocking { keepPlaylist(target) { bytes.inputStream() } }

    private fun keepsAsIs(bytes: ByteArray) {
        assertTrue(keep(bytes))
        assertArrayEquals(bytes, target.readBytes())
    }

    @Test fun plainListIsKept() = keepsAsIs(list.toByteArray())

    @Test fun notepadListIsKept() = keepsAsIs(byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + list.toByteArray(Charsets.UTF_16LE))

    @Test fun gzippedListIsKept() {
        val packed = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(list.toByteArray()) } }
        keepsAsIs(packed.toByteArray())
    }

    @Test fun pictureIsRefused() {
        assertFalse(keep(ByteArray(5_000) { (it * 7).toByte() }))
        assertFalse(target.exists())
    }

    @Test fun halfReadFileIsNotLeft() {
        var opened = 0
        val kept = runBlocking {
            keepPlaylist(target) {
                val whole = list.toByteArray().inputStream()
                if (opened++ == 0) whole else Broken(whole)
            }
        }
        assertFalse(kept)
        assertFalse(target.exists())
    }

    /** Gives a few bytes and fails, as a file on a disk that was pulled out. */
    private class Broken(private val from: InputStream) : InputStream() {
        private var left = 10
        override fun read(): Int = if (left-- > 0) from.read() else throw IOException("gone")
    }
}
