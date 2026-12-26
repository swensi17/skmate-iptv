package tv.own.owntv.features.drm

import android.content.Context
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

/** Back on a box that has just run out of memory: twice the time. */
private const val BACK_WITHIN_MS = 30_000L
private const val LOOK_MS = 10_000L

/** A page lost twice in this time will be lost again. */
private const val LOST_TWICE_MS = 60_000L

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
    var page by mutableStateOf<DrmPage?>(null)
        private set
    var ready by mutableStateOf(false)
        private set
    private val start = DrmStart(context.applicationContext)
    private val rest = DrmRest(SystemClock::elapsedRealtime)
    private val memory = DrmMemory(context) { rest.asked() }
    private lateinit var feed: DrmFeed
    private var closed = false

    /** The page is on its way back; what is pressed meanwhile waits for it. */
    private var waking = false
    private var late: Job? = null
    private var visible = true
    private var wanted = false
    private var lostAt = 0L
    private var wokeAt = 0L

    fun open(vm: LiveViewModel) {
        val hands = DrmHands(
            actions = { actions!! },
            ready = ::up,
            failed = ::fail,
            leave = ::leave,
            playing = ::plays,
            open = rest::over,
            listed = ::listed,
            known = start.known,
        )
        feed = DrmFeed(vm, settings, shell, DrmWords(context), scope, hands)
        // A box without a working WebView throws right here.
        if (!start.begin()) return fail("not to be tried again")
        make(READY_WITHIN_MS) { page -> feed.start(page::say) }
        memory.watch()
        scope.launch {
            while (!closed) {
                delay(LOOK_MS)
                if (ready && rest.mayGo(memory.low)) unload("the system is short of memory")
            }
        }
    }

    private fun make(within: Long, connected: (DrmPage) -> Unit) {
        page = runCatching { DrmPage(context, connected, heard = feed::heard, broken = ::fail, lost = ::lost) }
            .onFailure { Log.w(TAG, "no WebView", it) }.getOrNull()
        if (page == null) return fail("could not be made")
        late?.cancel()
        late = scope.launch {
            delay(within)
            if (!ready) fail("not ready in time")
        }
    }

    fun key(e: KeyEvent): Boolean {
        val name = drmKeyOf(e.keyCode) ?: return false
        rest.touch()
        if (page != null && !waking) page?.say(DrmRemote.key(name, e.isDown, e.repeatCount > 0))
        else if (e.isDown || waking) {
            rest.keep(name, e.isDown, e.repeatCount > 0)
            wake()
        }
        return true
    }

    /** A finger on the bare picture asks for the list, as it does with the page there. */
    fun tap() {
        rest.keep("ok", down = true, repeat = false)
        rest.keep("ok", down = false, repeat = false)
        wake()
    }

    /** The page goes, the channel plays on: the picture is the app's own. */
    private fun unload(why: String) {
        Log.i(TAG, "the page is put away: $why")
        drop()
        feed.rest()
    }

    private fun wake() {
        if (page != null || closed) return
        waking = true
        wanted = false
        val from = SystemClock.elapsedRealtime()
        wokeAt = from
        make(BACK_WITHIN_MS) { page ->
            Log.i(TAG, "the page is back after ${SystemClock.elapsedRealtime() - from} ms")
            feed.again(page::say)
        }
    }

    private fun listed() {
        if (!waking) return
        waking = false
        Log.i(TAG, "its lists are there after ${SystemClock.elapsedRealtime() - wokeAt} ms")
        rest.kept().forEach { (name, down) -> page?.say(DrmRemote.key(name, down, false)) }
    }

    private fun plays(p: DrmPlay) {
        rest.plays(p)
        if (page == null && rest.needed) call()
    }

    /** The system took the page's process, for memory as a rule: the design stays, the page is made anew. */
    private fun lost() {
        val now = SystemClock.elapsedRealtime()
        val again = lostAt != 0L && now - lostAt < LOST_TWICE_MS
        lostAt = now
        if (!ready || again) return fail("renderer")
        val open = rest.open
        rest.over(false)
        unload("its process is gone")
        if (open || rest.needed) call()
    }

    /** The page is needed: at once, or when the app is on the screen again. */
    private fun call() {
        if (visible) wake() else wanted = true
    }

    fun shown(on: Boolean) {
        visible = on
        if (on) page?.onResume() else page?.onPause()
        if (on && wanted) wake()
    }

    fun close() {
        closed = true
        memory.stop()
        start.done()
        drop()
    }

    private fun drop() {
        late?.cancel()
        waking = false
        ready = false
        actions?.picture(null)
        page?.close()
        page = null
    }

    private fun up() {
        start.done()
        ready = true
    }

    private fun leave() {
        scope.launch { settings.setDesign(SettingsRepository.Design.SKMATE) }
        actions?.picture(null)
        actions?.left()
    }

    private fun fail(why: String) {
        if (closed) return
        Log.w(TAG, "back to the app's own design: $why")
        close()
        sorry()
        leave()
    }
}
