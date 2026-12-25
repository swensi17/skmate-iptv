package tv.own.owntv.features.drm

import android.content.Context
import android.util.Log
import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.live.LiveViewModel

private const val TAG = "DrmDesign"

/** A design that has not come up by now will not: the slowest box needs about four seconds. */
private const val READY_WITHIN_MS = 15_000L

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

    /** Only the picture is on the screen: a view above it costs a weak box its straight way to the display. */
    var bare by mutableStateOf(false)
        private set
    private val start = DrmStart(context.applicationContext)

    fun open(vm: LiveViewModel) {
        val hands = DrmHands(
            actions = { actions!! },
            ready = ::up,
            failed = ::fail,
            leave = ::leave,
            bare = { bare = it },
        )
        val feed = DrmFeed(vm, settings, shell, DrmWords(context), scope, hands)
        // A box without a working WebView throws right here.
        page = if (!start.begin()) null else runCatching {
            DrmPage(context, connected = { page -> feed.start(page::say) }, heard = feed::heard, broken = ::fail)
        }.onFailure { Log.w(TAG, "no WebView", it) }.getOrNull()
        if (page == null) return fail("could not be made")
        scope.launch {
            delay(READY_WITHIN_MS)
            if (!ready) fail("not ready in time")
        }
    }

    fun key(e: KeyEvent): Boolean {
        val name = drmKeyOf(e.keyCode) ?: return false
        page?.say(DrmRemote.key(name, e.action == KeyEvent.ACTION_DOWN, e.repeatCount > 0))
        return true
    }

    fun close() {
        start.done()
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
        Log.w(TAG, "back to the app's own design: $why")
        close()
        sorry()
        leave()
    }
}
