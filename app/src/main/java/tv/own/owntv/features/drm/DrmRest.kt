package tv.own.owntv.features.drm

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.view.KeyEvent

/** Nobody has touched the remote for this long: the viewer watches, the list is not about to be opened. */
private const val QUIET_MS = 60_000L

/** Keys kept for a page on its way; more than that is a remote left under something. */
private const val KEYS_KEPT = 20

/**
 * When the design's page may be taken off the memory: the system is short of it, the picture plays by itself with
 * nothing of the design over it, and the remote has been quiet for a while. The next key brings the page back.
 */
internal class DrmRest(private val clock: () -> Long) {
    private var touched = clock()
    var open = true
        private set
    private var calm = false
    private var short = false
    private val keys = ArrayList<Pair<String, Boolean>>()

    fun touch() { touched = clock() }

    /** A page of the design is over the picture, or nothing is. */
    fun over(on: Boolean) {
        open = on
        touch()
    }

    /** An error, a pause and an empty screen have words of the design on them. */
    fun plays(p: DrmPlay) { calm = p.channel != null && p.phase != "failed" && !p.paused }

    /** The design has to be on the screen for what the picture does. */
    val needed: Boolean get() = !calm

    /** The system asked for memory; it is remembered until the page may go. */
    fun asked() { short = true }

    fun mayGo(low: Boolean): Boolean {
        if (open) short = false
        val go = calm && !open && (low || short) && clock() - touched >= QUIET_MS
        if (go) short = false
        return go
    }

    /** A key for a page that is not here yet; a held one counts once. */
    fun keep(name: String, down: Boolean, repeat: Boolean) {
        if (!repeat && keys.size < KEYS_KEPT) keys += name to down
    }

    fun kept(): List<Pair<String, Boolean>> = keys.toList().also { keys.clear() }
}

/** The system's own words about memory. Newer Android no longer tells a running app: there it is asked. */
internal class DrmMemory(context: Context, private val short: () -> Unit) : ComponentCallbacks2 {
    private val app = context.applicationContext
    private val manager = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager

    val low: Boolean get() = ActivityManager.MemoryInfo().also(manager::getMemoryInfo).lowMemory

    fun watch() = app.registerComponentCallbacks(this)
    fun stop() = app.unregisterComponentCallbacks(this)

    @Suppress("DEPRECATION") // Boxes with older Android are told by it
    override fun onTrimMemory(level: Int) {
        // UI_HIDDEN is every press of Home, not a shortage.
        val running = level in ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW until ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN
        if (running || level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) short()
    }

    override fun onConfigurationChanged(newConfig: Configuration) = Unit

    @Deprecated("Part of the older interface")
    override fun onLowMemory() = short()
}

internal val KeyEvent.isDown: Boolean get() = action == KeyEvent.ACTION_DOWN
