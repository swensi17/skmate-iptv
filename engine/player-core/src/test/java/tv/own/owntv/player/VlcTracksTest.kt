package tv.own.owntv.player

import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.videolan.libvlc.Media
import org.videolan.libvlc.interfaces.IMedia

/** The sounds of a live stream, which libVLC finds after its picture. */
class VlcTracksTest {
    /** A Media as the library has it: the list of the first read is kept until it is dropped. */
    private class Stream {
        var tracks: List<IMedia.Track> = emptyList()
        var kept: List<IMedia.Track>? = null

        val media = Proxy.newProxyInstance(IMedia::class.java.classLoader, arrayOf(IMedia::class.java)) { _, method, args ->
            val list = kept ?: tracks.also { kept = it }
            when (method.name) {
                "getTrackCount" -> list.size
                "getTrack" -> list.getOrNull(args[0] as Int)
                else -> error(method.name)
            }
        } as IMedia
    }

    private fun ac3(id: Int) = IMedia.AudioTrack("A52 Audio (aka AC3)", "a52 ", 0, id, 0, 0, 0, "rus", null, 6, 48_000)

    @Test
    fun `sounds found after the first read are there`() {
        val stream = Stream()
        assertEquals(0, stream.media.trackCount)
        stream.tracks = listOf(ac3(257), ac3(258))
        val sounds = VlcTracks.sounds(stream.media) { stream.kept = null }
        assertEquals(listOf(257, 258), sounds.map { it.id })
        assertEquals("5.1 · Dolby Digital", VlcTracks.detail(sounds, 258))
    }

    @Test
    fun `the library still keeps its list under this name`() {
        assertNotNull(Media::class.java.getDeclaredField(VlcTracks.KEPT_LIST))
    }
}
