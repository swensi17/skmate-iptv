package tv.own.owntv.player

import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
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

    private fun sound(id: Int, codec: String, channels: Int) =
        IMedia.AudioTrack(codec, "", 0, id, 0, 0, 0, "rus", null, channels, 48_000)

    /** Media counts its tracks from zero, whatever numbers the stream (and the player's own list) gives them. */
    private val both = listOf(sound(1, "A52 Audio (aka AC3)", 6), sound(2, "MPEG AAC Audio", 2))

    @Test
    fun `sounds found after the first read are there`() {
        val stream = Stream()
        assertEquals(0, stream.media.trackCount)
        stream.tracks = both
        assertEquals(both, VlcTracks.sounds(stream.media) { stream.kept = null })
    }

    @Test
    fun `each sound of the player's list is described by its place`() {
        val details = VlcTracks.details(both, listed = 2)
        assertEquals("5.1 · Dolby Digital", details[0])
        assertTrue(details[1].orEmpty().endsWith("AAC"))
        assertEquals(listOf(null, null, null), VlcTracks.details(both, listed = 3))
        assertEquals(listOf("rus", "rus"), VlcTracks.languages(both, listed = 2))
        assertEquals(listOf(null, null, null), VlcTracks.languages(both, listed = 3))
    }

    @Test
    fun `the library still keeps its list under this name`() {
        assertNotNull(Media::class.java.getDeclaredField(VlcTracks.KEPT_LIST))
    }
}
