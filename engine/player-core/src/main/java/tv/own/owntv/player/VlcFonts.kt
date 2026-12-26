package tv.own.owntv.player

import java.io.File

/**
 * The font list libVLC draws subtitles with. It reads every font of the TV for it once after an installation, and by
 * itself does that inside the first video output: the sound played and the window stayed black until it was through,
 * for up to a minute on a slow box. The list is made ahead of the first channel instead ([SharedLibVlc.warmUp]).
 */
internal class VlcFonts(private val cacheDir: File) {
    @Volatile private var built = false

    /** A list is kept from an earlier start: the first picture waits for nothing. */
    private val kept: Boolean by lazy { cacheDir.list().orEmpty().any { CACHE_FILE in it } }

    val ready: Boolean get() = built || kept

    /** [make] reads the fonts, or finds its list still good. Whatever comes of it, nobody waits for it after that. */
    fun prepare(make: () -> Boolean) {
        val had = kept
        val from = System.nanoTime()
        val done = runCatching(make)
        built = true
        val ms = (System.nanoTime() - from) / NANOS_IN_MS
        if (!had || ms > SLOW_MS) LiveDiagnosticsLog.event("subtitle fonts read in ${ms}ms: ${done.getOrDefault(false)}")
    }

    companion object {
        /** Where libVLC keeps the list, under the home folder it is given ([home]). */
        fun under(home: File) = VlcFonts(File(home, FOLDER))

        private const val FOLDER = ".cache/fontconfig"
        private const val CACHE_FILE = ".cache-"
        private const val NANOS_IN_MS = 1_000_000L
        private const val SLOW_MS = 500L
    }
}

/** Which player opens a channel left on Auto. */
internal object AutoPlayer {
    /**
     * The TV's own player, where it is known to do better ([remembered]), where only it can ([tunnel]), and for a
     * channel opened before libVLC can draw ([fontsReady]): it needs no fonts, and the picture comes at once.
     */
    fun system(tunnel: Boolean, remembered: Boolean, fontsReady: Boolean): Boolean = tunnel || remembered || !fontsReady
}
