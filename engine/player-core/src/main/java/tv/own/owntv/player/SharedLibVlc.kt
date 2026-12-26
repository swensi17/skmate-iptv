package tv.own.owntv.player

import android.content.Context
import org.videolan.libvlc.LibVLC
import tv.own.owntv.player.engine.VlcEngine

/**
 * One libVLC instance for the whole app. Loading it (native libraries, plugin scan) took a noticeable
 * moment on the interface thread at the first channel, and every Multiview tile built its own copy.
 * [warmUp] builds it in the background at app start, so the first channel opens on a ready instance.
 */
object SharedLibVlc {
    @Volatile private var instance: LibVLC? = null

    @Volatile private var fonts: VlcFonts? = null

    /** libVLC can draw at once; false while the TV's fonts are read for the first time ([VlcFonts]). */
    val fontsReady: Boolean get() = fonts?.ready ?: true

    /**
     * libVLC's libraries are here and loaded ([VlcEngine]); the channel plays on the system player otherwise. One not
     * built at the start, because this viewer did not use it, is made ready from now on.
     */
    fun usable(context: Context): Boolean {
        if (!VlcEngine.load(context)) return false
        if (fonts == null) warmUp(context)
        return true
    }

    /** The background build in progress, so a channel that cannot wait for it can hurry it. */
    @Volatile private var warming: Thread? = null

    /**
     * At the app's start. The libraries are not in the APK: where they are not here yet they are fetched, and channels
     * play on the system player meanwhile. Built ahead only for a viewer whose channels play on libVLC.
     */
    fun start(context: Context) = VlcEngine.start(context) { if (LivePlayerChoice.usesVlc(context)) warmUp(context) }

    fun get(context: Context): LibVLC {
        instance?.let { return it }
        // The first channel waits here for the background build. At the lowest priority it got the processor last
        // of all in the busiest seconds of the start, and the channel with it.
        warming?.let { runCatching { it.priority = Thread.MAX_PRIORITY } }
        return build(context)
    }

    private fun build(context: Context): LibVLC = instance ?: synchronized(this) {
        check(VlcEngine.load(context)) { "libVLC is not here" }
        instance ?: LibVLC(context.applicationContext, options(context)).also { instance = it }
    }

    /**
     * Builds the instance on a background thread; a failure is left for the first real use to report. A weak box
     * waits until its first screen is drawn: at start-up the build competed with the interface for what little
     * there is, and left to the first channel it held the interface thread.
     */
    fun warmUp(context: Context) {
        val app = context.applicationContext
        val waitMs = if (tv.own.owntv.core.player.PlayerBudget.of(app).lowSpec) WEAK_BOX_WAIT_MS else 0L
        val list = VlcFonts.under(app.getDir(HOME_DIR, Context.MODE_PRIVATE)).also { fonts = it }
        val thread = Thread({
            val vlc = runCatching {
                if (waitMs > 0) Thread.sleep(waitMs)
                build(app)
            }
            warming = null
            list.prepare { vlc.getOrThrow().buildFontCache() }
        }, THREAD_NAME)
        thread.priority = Thread.MIN_PRIORITY
        warming = thread
        thread.start()
    }

    private fun options(context: Context) = arrayListOf(
        "--http-reconnect",
        // Interlaced channels (576i) come out of the decoder as fields; let libVLC pick a deinterlacer.
        "--deinterlace=-1",
        "--deinterlace-mode=yadif",
        "--audio-time-stretch",
        "--stats",
        // The direct output unless this box was switched to OpenGL: see VlcVideoOutput, LivePreviewEngine.attach.
        "--vout=${VlcVideoOutput.module(context)}",
    )

    private const val THREAD_NAME = "vlc-warmup"

    /** The folder LibVLC takes for its home. */
    private const val HOME_DIR = "vlc"
    private const val WEAK_BOX_WAIT_MS = 4_000L
}
