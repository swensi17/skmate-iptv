package tv.own.owntv.features.drm

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.live.LiveViewModel

private const val TAG = "DrmDesign"

/** A design that has not come up by now will not: the slowest box needs about four seconds. */
private const val READY_WITHIN_MS = 15_000L

/** A page from the site has less time: the app's own one still has to come up after it. */
private const val KEPT_WITHIN_MS = 8_000L

/** The site is asked well after the design has come up, and looked at again while it stays. */
private const val LOOK_AFTER_MS = 60_000L
private const val LOOK_AGAIN_MS = 60 * 60_000L

/** Back on a box that has just run out of memory: twice the time. */
private const val BACK_WITHIN_MS = 30_000L
private const val LOOK_MS = 10_000L

/** A page lost twice in this time will be lost again. */
private const val LOST_TWICE_MS = 60_000L

/** The page of the design as it comes and goes: there, on its way, or put away. */
internal class DrmPlace(private val scope: CoroutineScope) {
    var page by mutableStateOf<DrmPage?>(null)
        private set
    var ready by mutableStateOf(false)
        private set
    private var late: Job? = null

    /** Makes a page; [broken] hears why there is none, also when it is not up [within] the time. */
    fun make(within: Long, broken: (String) -> Unit, build: () -> DrmPage) {
        // A box without a working WebView throws right here.
        page = runCatching(build).onFailure { Log.w(TAG, "no WebView", it) }.getOrNull()
        if (page == null) return broken("could not be made")
        late?.cancel()
        late = scope.launch {
            delay(within)
            if (!ready) broken("not ready in time")
        }
    }

    fun up() { ready = true }

    fun drop() {
        late?.cancel()
        ready = false
        page?.close()
        page = null
    }
}

/** One time of the design on the screen: its page, what feeds it, and the way back when it does not work. */
internal class DrmSession(
    private val context: Context,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
    /** Said to the viewer when the app went back to its own look by itself. */
    private val sorry: () -> Unit,
) {
    val shell = MutableStateFlow(DrmShell())
    var actions: DrmActions? = null
    private val place = DrmPlace(scope)
    val page: DrmPage? get() = place.page
    val ready: Boolean get() = place.ready
    private val start = DrmStart(context.applicationContext)
    private val site = DrmLine(context.applicationContext)

    /** The page from the site this time of the design runs on; null for the app's own. */
    private var kept: DrmKept? = null

    /** The design has been on the screen. */
    private var seen = false
    private val rest = DrmRest(SystemClock::elapsedRealtime)
    private val memory = DrmMemory(context) { rest.asked() }
    private lateinit var feed: DrmFeed
    private var closed = false

    /** The page is on its way back; what is pressed meanwhile waits for it. */
    private var waking = false

    /** The app is on the screen; a page needed while it is not comes with it. */
    private var visible = true
    private var wanted = false
    private var lostAt = 0L
    private var wokeAt = 0L
    private var openedAt = 0L

    private val watch = object : DrmWatch {
        override fun plays(p: DrmPlay) {
            rest.plays(p)
            if (page == null && rest.needed) wake()
        }

        override fun over(on: Boolean) = rest.over(on)

        override fun listed() {
            if (!waking) return
            waking = false
            Log.i(TAG, "its lists are there after ${SystemClock.elapsedRealtime() - wokeAt} ms")
            rest.kept().forEach { (name, down) -> page?.say(DrmRemote.key(name, down, false)) }
        }
    }

    fun open(vm: LiveViewModel) {
        val hands = DrmHands(
            actions = { actions!! },
            ready = ::up,
            failed = ::fail,
            leave = ::leave,
            watch = watch,
            known = start.known,
        )
        feed = DrmFeed(vm, settings, shell, DrmWords(context), scope, hands)
        if (!start.begin()) return fail("not to be tried again")
        openedAt = SystemClock.elapsedRealtime()
        kept = site.choose(start.cut)
        make(READY_WITHIN_MS)
        // Older Android draws the page in the app's own process and gives nothing back for it (measured on Android 7).
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        memory.watch()
        scope.launch {
            while (!closed) {
                delay(LOOK_MS)
                if (ready && rest.mayGo(memory.low)) unload("the system is short of memory")
            }
        }
    }

    private fun make(within: Long) {
        val from = kept
        // A page that has already worked here is given the time of the app's own.
        val time = if (from == null || seen) within else KEPT_WITHIN_MS
        place.make(time, ::fail) {
            DrmPage(context, from, { p -> feed.meet(seen, p::say) }, feed::heard, ::fail, ::lost)
        }
    }

    private fun up() {
        start.done()
        place.up()
        if (seen) return
        seen = true
        Log.i(TAG, "up after ${SystemClock.elapsedRealtime() - openedAt} ms")
        scope.launch {
            delay(LOOK_AFTER_MS)
            while (!closed) {
                site.look()
                delay(LOOK_AGAIN_MS)
            }
        }
    }

    fun key(e: KeyEvent): Boolean {
        val name = drmKeyOf(e.keyCode) ?: return false
        val down = e.action == KeyEvent.ACTION_DOWN
        rest.touch()
        if (page != null && !waking) {
            page?.say(DrmRemote.key(name, down, e.repeatCount > 0))
        } else if (down || waking) {
            rest.keep(name, down, e.repeatCount > 0)
            wake()
        }
        return true
    }

    /** A finger on the bare picture asks for the list, as it does with the page there. */
    fun tap() {
        listOf(true, false).forEach { rest.keep("ok", it, repeat = false) }
        wake()
    }

    fun shown(on: Boolean) {
        visible = on
        if (on) page?.onResume() else page?.onPause()
        if (on && wanted) wake()
    }

    /** The page goes, the channel plays on: the picture is the app's own. */
    private fun unload(why: String) {
        Log.i(TAG, "the page is put away: $why")
        waking = false
        actions?.picture(null)
        place.drop()
        feed.rest()
    }

    private fun wake() {
        wanted = !visible
        if (page != null || closed || !visible) return
        waking = true
        wokeAt = SystemClock.elapsedRealtime()
        make(BACK_WITHIN_MS)
    }

    /** The system took the page's process, for memory as a rule: the design stays, the page is made anew. */
    private fun lost() {
        val now = SystemClock.elapsedRealtime()
        val twice = lostAt != 0L && now - lostAt < LOST_TWICE_MS
        lostAt = now
        if (!ready || twice) return fail("renderer")
        val open = rest.open
        rest.over(false)
        unload("its process is gone")
        if (open || rest.needed) wake()
    }

    fun close() {
        closed = true
        memory.stop()
        start.done()
        actions?.picture(null)
        place.drop()
    }

    private fun leave() {
        scope.launch { settings.setDesign(SettingsRepository.Design.SKMATE) }
        actions?.picture(null)
        actions?.left()
    }

    private fun fail(why: String) {
        if (closed) return
        val from = kept
        if (from != null) {
            // The page from the site did not work: the app's own takes its place at once.
            Log.w(TAG, "page ${from.release.page} of the site is given up: $why")
            from.store.reject(from.release)
            kept = null
            lostAt = 0L
            unload("another takes its place")
            return wake()
        }
        Log.w(TAG, "back to the app's own design: $why")
        close()
        sorry()
        leave()
    }
}
