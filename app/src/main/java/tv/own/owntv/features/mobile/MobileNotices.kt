@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import tv.own.owntv.MainActivity
import tv.own.owntv.features.mobile.kit.MobileArt
import tv.own.owntv.features.mobile.kit.MobileCorner
import tv.own.owntv.features.mobile.kit.MobileCornerShape
import tv.own.owntv.features.mobile.kit.MobileHaptics
import tv.own.owntv.features.mobile.kit.MobileProblem
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.kit.felt
import tv.own.owntv.features.mobile.kit.mobileAccent
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.TvNotices
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.MotionPrefs
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.StagePalette

@Suppress("MagicNumber")
private val Done = Color(0xFF34C759)
private val SheetShape = RoundedCornerShape(bottomStart = MobileCorner, bottomEnd = MobileCorner)

/** What a swipe over the sheet comes to, kept apart from the drawing so it can be tested. */
internal object NoticeRules {
    private const val FAR = 0.3f
    private const val FLICK = -900f

    /** Below its place the sheet hardly gives. */
    private const val LOOSE = 0.15f

    fun follow(moved: Float): Float = if (moved > 0f) moved * LOOSE else moved

    /** Let go [moved] pixels away (up is less than zero) at [velocity]. */
    fun leaves(moved: Float, velocity: Float, height: Float): Boolean = moved < 0f && (velocity < FLICK || (moved < -height * FAR && velocity <= -FLICK))

    /**
     * The one shown first. An older one gives way unless it has something to press: that one waits for its turn.
     * [items] come newest first.
     */
    fun outdated(items: List<TvNotices.Notice>): List<TvNotices.Notice> = items.drop(1).filter { it.action == null }
}

/** The sheet hanging from the top edge: how much of it is shown, and how far a finger has pushed it. */
@Stable
private class NoticeMotion(private val scope: CoroutineScope) {
    val shown = Animatable(0f)
    var height by mutableIntStateOf(0)
    var held by mutableStateOf(false)
        private set
    private var raw by mutableFloatStateOf(0f)
    val moved: Float get() = NoticeRules.follow(raw)

    suspend fun come() {
        raw = 0f
        shown.animateTo(1f, tween(MotionPrefs.partMs(MotionPrefs.Part.PAGES, COMES_MS), easing = LinearOutSlowInEasing))
    }

    suspend fun leave() = shown.animateTo(0f, tween(MotionPrefs.partMs(MotionPrefs.Part.PAGES, GOES_MS), easing = FastOutLinearInEasing))

    fun grab() {
        held = true
    }

    fun drag(by: Float) {
        raw += by
    }

    fun letGo(velocity: Float, onGone: () -> Unit) {
        if (NoticeRules.leaves(raw, velocity, height.toFloat())) {
            // Still held until it is away: its own time must not run out in the middle.
            scope.launch {
                leave()
                held = false
                onGone()
            }
        } else {
            held = false
            scope.launch { animate(raw, 0f, animationSpec = tween(MotionPrefs.partMs(MotionPrefs.Part.PAGES, GOES_MS))) { v, _ -> raw = v } }
        }
    }

    private companion object {
        const val COMES_MS = 280
        const val GOES_MS = 200
    }
}

/**
 * The windows opened over the app, the last one on top. A message is shown in that one only: in the app's own window it
 * would lie under the page, and its way back would never be seen.
 */
internal object NoticeWindows {
    private val open = mutableStateListOf<Any>()
    val top: Any? get() = open.lastOrNull()

    fun opened(window: Any) {
        open += window
    }

    fun closed(window: Any) {
        open -= window
    }
}

/** [MobileNotices] of a window over the app, for as long as it is there. */
@Composable
internal fun MobileWindowNotices(modifier: Modifier = Modifier) {
    val window = remember { Any() }
    DisposableEffect(window) {
        NoticeWindows.opened(window)
        onDispose { NoticeWindows.closed(window) }
    }
    MobileNotices(modifier, window)
}

/**
 * The app's short messages, the same ones the TV shows at its top: a sheet that comes down from the top edge, waits
 * and goes back up by itself or under a finger. [window] is the one it is drawn in, null for the app's own.
 */
@Composable
internal fun MobileNotices(modifier: Modifier = Modifier, window: Any? = null) {
    val scope = rememberCoroutineScope()
    val motion = remember(scope) { NoticeMotion(scope) }
    val waiting = if (NoticeWindows.top === window) TvNotices.items.filter { it.kind != FAILURE } else emptyList()
    val next = waiting.firstOrNull()
    var notice by remember { mutableStateOf<TvNotices.Notice?>(null) }
    LaunchedEffect(next?.id) {
        if (next == null) {
            motion.leave()
            notice = null
            return@LaunchedEffect
        }
        TvNotices.items.removeAll(NoticeRules.outdated(waiting))
        notice = next
        motion.come()
        delay(next.millis)
        snapshotFlow { motion.held }.first { !it }
        motion.leave()
        TvNotices.items.remove(next)
    }
    val said = notice ?: return
    if (MainActivity.from(LocalContext.current)?.inPip == true) return
    // Over a picture that took the whole screen there is no clock above it, and a light sheet would blind.
    val dark = WindowInsets.statusBars.getTop(LocalDensity.current) == 0
    CompositionLocalProvider(LocalStagePalette provides if (dark) StagePalette.Dark else LocalStagePalette.current) {
        NoticeSheet(said, motion, modifier) { TvNotices.items.remove(said) }
    }
}

@Composable
private fun NoticeSheet(notice: TvNotices.Notice, motion: NoticeMotion, modifier: Modifier, onGone: () -> Unit) {
    Column(
        modifier.widthIn(max = 560.dp).fillMaxWidth().onSizeChanged { motion.height = it.height }
            .graphicsLayer {
                alpha = if (motion.height == 0) 0f else 1f
                translationY = (motion.shown.value - 1f) * (size.height + ShadowRoom.toPx()) + motion.moved
            }
            .draggable(
                rememberDraggableState(motion::drag), Orientation.Vertical, onDragStarted = { motion.grab() },
                onDragStopped = { velocity -> motion.letGo(velocity, onGone) },
            )
            .shadow(12.dp, SheetShape).clip(SheetShape).background(mobilePanelColor())
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .semantics {
                liveRegion = LiveRegionMode.Polite
                dismiss { onGone(); true }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        key(notice.id) {
            Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                NoticeMark(notice.done)
                Column(Modifier.weight(1f).padding(start = 14.dp, end = 12.dp, top = 8.dp, bottom = 8.dp)) {
                    Text(notice.title, style = MobileType.Row, color = StageColors.Text)
                    notice.text?.let { Text(it, style = MobileType.Line, color = StageColors.Muted, modifier = Modifier.padding(top = 2.dp)) }
                }
                notice.action?.let { NoticeAction(it, onGone) }
            }
        }
        Box(Modifier.padding(top = 2.dp, bottom = 8.dp).size(width = 36.dp, height = 4.dp).background(StageColors.Muted.copy(alpha = HANDLE), CircleShape))
    }
}

private val ShadowRoom = 24.dp
private const val HANDLE = 0.4f

@Composable
private fun NoticeMark(done: Boolean) {
    if (done) {
        Box(Modifier.size(26.dp).background(Done, CircleShape), contentAlignment = Alignment.Center) { OwnTVIcon(OwnTVIcon.CHECK, Color.White, Modifier.size(17.dp)) }
    } else {
        OwnTVIcon(OwnTVIcon.INFO, StageColors.Muted, Modifier.size(26.dp))
    }
}

@Composable
private fun NoticeAction(action: TvNotices.Action, onUsed: () -> Unit) {
    val use = felt(MobileHaptics.PRESS) {
        onUsed()
        action.run()
    }
    Box(
        Modifier.heightIn(min = 48.dp).clip(MobileCornerShape).clickable(role = Role.Button, onClick = use).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(action.label, style = MobileType.Button, color = mobileAccent)
    }
}

private const val FAILURE = "mobile-failure"

/** Something did not work out: said in the middle of the window, see [MobileFailures]. */
internal fun showFailure(text: String) = TvNotices.show(text, kind = FAILURE)

@Composable
internal fun MobileFailures(modifier: Modifier = Modifier) {
    val notice = TvNotices.items.firstOrNull { it.kind == FAILURE } ?: return
    key(notice.id) { MobileProblem(notice.title, MobileArt.ARCHIVE, modifier) { TvNotices.items.remove(notice) } }
}
