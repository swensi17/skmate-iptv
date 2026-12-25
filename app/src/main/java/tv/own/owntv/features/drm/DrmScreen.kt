package tv.own.owntv.features.drm

import android.util.Log
import android.view.KeyEvent
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.MainActivity
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.sync.SyncActivityTracker
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.player.describe
import tv.own.owntv.ui.components.TvNotices
import kotlin.math.roundToInt

private const val TAG = "DrmDesign"

/** A design that has not come up by now will not: the slowest box needs about four seconds. */
private const val READY_WITHIN_MS = 15_000L
private const val NOTICE_MS = 6_000L

/** The playlists as the design lists them; [playing] is the full-screen picture. */
@Composable
internal fun rememberDrmShell(playlists: List<SourceEntity>, active: Long, playing: Boolean): DrmShell {
    val syncs by koinInject<SyncActivityTracker>().active.collectAsStateWithLifecycle()
    return remember(playlists, active, playing, syncs.isEmpty()) {
        DrmShell(playlists.map { DrmPlaylist(it.id, it.name, it.id == active) }, loading = syncs.isNotEmpty(), playing = playing)
    }
}

/** The picture in the window the design keeps for it, by its shares of the screen. */
internal fun drmPictureAt(box: DrmBox): Modifier = Modifier.layout { measurable, constraints ->
    val w = constraints.maxWidth
    val h = constraints.maxHeight
    val placed = measurable.measure(
        Constraints.fixed((box.width * w).roundToInt().coerceAtLeast(1), (box.height * h).roundToInt().coerceAtLeast(1)),
    )
    layout(w, h) { placed.place((box.left * w).roundToInt(), (box.top * h).roundToInt()) }
}

/**
 * The DRM design over the picture. [here]: it is on the screen and has the remote; otherwise a screen of the app
 * stands in its place and the page waits as it was left. Whatever goes wrong, the app goes back to its own look.
 */
@Composable
internal fun DrmScreen(here: Boolean, liveVm: LiveViewModel, shell: DrmShell, actions: DrmActions, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val settings = koinInject<SettingsRepository>()
    val scope = rememberCoroutineScope()
    val act by rememberUpdatedState(actions)
    val state = remember { MutableStateFlow(shell) }
    SideEffect { state.value = shell }
    val start = remember { DrmStart(context.applicationContext) }
    var page by remember { mutableStateOf<DrmPage?>(null) }
    var ready by remember { mutableStateOf(false) }
    val sorry = stringResource(R.string.settings_design_failed)

    fun fail(why: String) {
        Log.w(TAG, "back to the app's own design: $why")
        start.done()
        page?.close()
        page = null
        act.picture(null)
        TvNotices.show(sorry, null, NOTICE_MS)
        scope.launch { settings.setDesign(SettingsRepository.Design.SKMATE) }
        act.left()
    }

    DisposableEffect(Unit) {
        var feed: DrmFeed? = null
        val made = if (!start.begin()) null else runCatching {
            DrmPage(context, connected = { page?.let { feed?.start(it::say) } }, heard = { feed?.heard(it) }, broken = ::fail)
        }.onFailure { Log.w(TAG, "no WebView", it) }.getOrNull()
        feed = DrmFeed(
            context, liveVm, settings, state, scope,
            failure = { f -> f.describe { id, args -> context.resources.getString(id, *args.toTypedArray()) } },
            // The actions of the moment, not those the feed was made with.
            act = DrmHands(
                actions = { act },
                ready = { start.done(); ready = true },
                failed = ::fail,
                leave = { scope.launch { settings.setDesign(SettingsRepository.Design.SKMATE) }; act.picture(null); act.left() },
            ),
        )
        page = made
        if (made == null) fail("could not be made")
        onDispose {
            start.done()
            act.picture(null)
            page?.close()
            page = null
        }
    }
    LaunchedEffect(Unit) {
        delay(READY_WITHIN_MS)
        if (!ready && page != null) fail("not ready in time")
    }
    LaunchedEffect(here, ready) { if (ready) page?.say(DrmSay.suspend(!here)) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { page?.onPause() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { page?.onResume() }

    val activity = MainActivity.from(context)
    DisposableEffect(here, activity) {
        val door: (KeyEvent) -> Boolean = door@{ e ->
            val name = drmKeyOf(e.keyCode) ?: return@door false
            page?.say(DrmSay.key(name, e.action == KeyEvent.ACTION_DOWN, e.repeatCount > 0))
            true
        }
        if (here) activity?.keyDoor = door
        onDispose { if (activity?.keyDoor === door) activity.keyDoor = null }
    }

    // Nothing plays: the page stands on black, not over the screens of the app.
    Box(modifier.then(if (here && !shell.playing) Modifier.background(Color.Black) else Modifier)) {
        page?.let { web ->
            AndroidView(
                factory = { web },
                modifier = Modifier.fillMaxSize(),
                update = { it.visibility = if (here) View.VISIBLE else View.INVISIBLE },
            )
        }
    }
}
