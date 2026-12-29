package tv.own.owntv.player

import org.videolan.libvlc.Media
import org.videolan.libvlc.interfaces.IMedia

/**
 * The stream's tracks as libVLC's Media describes them. Media keeps the list of its first read for good (only a
 * re-parse renews it), and the first read comes while a live stream has shown its picture alone: its sounds, and a
 * size the demuxer learns later, were never seen. So the kept list is dropped before a read that needs all of them.
 */
internal object VlcTracks {
    /** Media's kept list, by the library's own name (kept by the app's ProGuard rules for org.videolan). */
    internal const val KEPT_LIST = "mNativeTracks"

    private val kept: java.lang.reflect.Field? by lazy {
        runCatching { Media::class.java.getDeclaredField(KEPT_LIST).apply { isAccessible = true } }.getOrNull()
    }

    fun forget(media: IMedia) {
        val field = kept ?: return
        synchronized(media) { runCatching { field.set(media, null) } }
    }

    /** Every sound the stream has by now. */
    fun sounds(media: IMedia, forget: (IMedia) -> Unit = ::forget): List<IMedia.AudioTrack> {
        forget(media)
        return (0 until media.trackCount).mapNotNull { media.getTrack(it) as? IMedia.AudioTrack }
    }

    /**
     * The line under each of the [listed] sounds of the menu: the player's list names them, its Media knows what they
     * are. The two number them differently (the player by the stream's own numbers, Media by a counter), only the order
     * is one; where their lengths differ no sound is described by another one's words.
     */
    fun details(sounds: List<IMedia.AudioTrack>, listed: Int): List<String?> =
        if (sounds.size == listed) sounds.map { SoundTrackText.detail(it.codec, it.channels) } else List(listed) { null }

    /** The language of each of them, on the same terms. */
    fun languages(sounds: List<IMedia.AudioTrack>, listed: Int): List<String?> =
        if (sounds.size == listed) sounds.map { it.language?.ifBlank { null } } else List(listed) { null }
}
