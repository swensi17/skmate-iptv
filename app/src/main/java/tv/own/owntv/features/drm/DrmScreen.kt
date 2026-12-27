package tv.own.owntv.features.drm

import android.view.KeyEvent
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt
import org.koin.compose.koinInject
import tv.own.owntv.MainActivity
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.sync.SyncActivityTracker
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.ui.components.TvNotices
import tv.own.owntv.ui.theme.LocalPopupFontScaleFactor
import tv.own.owntv.ui.theme.LocalPopupSizeScaleFactor

private const val NOTICE_MS = 6_000L

/** Whether the viewer chose this design. */
@Composable
internal fun rememberDrmChosen(settings: SettingsRepository): Boolean {
    val design by settings.design.collectAsStateWithLifecycle(SettingsRepository.Design.SKMATE)
    return design == SettingsRepository.Design.DRM
}

/** The playlists as the design lists them; [playing]: the picture is on the whole screen. */
@Composable
internal fun rememberDrmShell(playlists: List<SourceEntity>, active: Long, playing: Boolean): DrmShell {
    val syncs by koinInject<SyncActivityTracker>().active.collectAsStateWithLifecycle()
    val loading = syncs.isNotEmpty()
    return remember(playlists, active, playing, loading) {
        DrmShell(playlists.map { DrmPlaylist(it.id, it.name, it.id == active) }, loading, playing)
    }
}

/**
 * The picture in the window the design keeps for it, by its shares of the screen; on all of it without one.
 * [at] is read as the picture is laid out: a list that opens moves the picture alone, the shell is not composed anew.
 */
@Composable
internal fun rememberDrmPicture(at: () -> DrmBox?): Modifier = remember { drmPictureAt(at) }

private fun drmPictureAt(at: () -> DrmBox?): Modifier = Modifier.layout { measurable, constraints ->
    val w = constraints.maxWidth
    val h = constraints.maxHeight
    val box = at() ?: DrmBox(0f, 0f, 1f, 1f)
    val wide = (box.width * w).roundToInt().coerceAtLeast(1)
    val high = (box.height * h).roundToInt().coerceAtLeast(1)
    val placed = measurable.measure(Constraints.fixed(wide, high))
    layout(w, h) { placed.place((box.left * w).roundToInt(), (box.top * h).roundToInt()) }
}

/**
 * The DRM design over the picture. [here]: it is on the screen and has the remote; otherwise a screen of the app
 * stands in its place and the page waits as it was left. Whatever goes wrong, the app goes back to its own look.
 */
@Composable
internal fun DrmScreen(here: Boolean, liveVm: LiveViewModel, shell: DrmShell, actions: DrmActions) {
    val context = LocalContext.current
    val settings = koinInject<SettingsRepository>()
    val scope = rememberCoroutineScope()
    val sorry = rememberUpdatedState(stringResource(R.string.settings_design_failed))
    val session = remember {
        DrmSession(context, settings, scope) { TvNotices.show(sorry.value, null, NOTICE_MS) }
    }
    SideEffect {
        session.shell.value = shell
        session.actions = actions
    }
    DisposableEffect(session) {
        session.open(liveVm)
        onDispose { session.close() }
    }
    val text = LocalDensity.current.fontScale
    val popup = LocalPopupFontScaleFactor.current * LocalPopupSizeScaleFactor.current
    LaunchedEffect(here, text, popup, session.ready) {
        if (session.ready) session.page?.say(DrmRemote.suspend(!here, text, popup))
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { session.shown(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { session.shown(true) }
    DrmKeys(here, session)

    // Nothing plays: the page stands on black, not over the screens of the app.
    Box(Modifier.fillMaxSize().then(if (here && !shell.playing) Modifier.background(Color.Black) else Modifier)) {
        val web = session.page
        if (web != null) {
            // One page may take another's place at once: each has a view of its own.
            key(web) {
                AndroidView(
                    factory = { web },
                    modifier = Modifier.fillMaxSize(),
                    update = { it.visibility = if (here) View.VISIBLE else View.INVISIBLE },
                )
            }
        } else if (here) {
            Box(Modifier.fillMaxSize().pointerInput(session) { detectTapGestures { session.tap() } })
        }
    }
}

/** While the design is on the screen the remote is its own, whatever holds the focus. */
@Composable
private fun DrmKeys(here: Boolean, session: DrmSession) {
    val activity = MainActivity.from(LocalContext.current)
    DisposableEffect(here, activity, session) {
        val door: (KeyEvent) -> Boolean = session::key
        if (here) activity?.keyDoor = door
        onDispose { if (activity?.keyDoor === door) activity.keyDoor = null }
    }
}
