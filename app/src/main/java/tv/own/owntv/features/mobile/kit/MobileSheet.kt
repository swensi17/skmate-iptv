@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.mobile.kit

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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.tv.material3.Text
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import tv.own.owntv.ui.theme.DevicePerf
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.MotionPrefs
import tv.own.owntv.ui.theme.StageColors

/** The motion of one sheet: how much of it is shown, and how far a finger has pulled it down. */
private class SheetMotion(private val scope: CoroutineScope, private val feel: (MobileHaptics) -> Unit, private val onGone: () -> Unit) : NestedScrollConnection {
    val shown = Animatable(0f)
    var height by mutableIntStateOf(0)
    var pulled by mutableFloatStateOf(0f)
    var closing by mutableStateOf(false)
        private set
    private val far: Boolean get() = pulled > height * CLOSE_SHARE

    /** Down by [d], or back up again; answers how much of it was used. */
    fun pull(d: Float): Float {
        val before = pulled
        val wasFar = far
        pulled = (pulled + d).coerceAtLeast(0f)
        if (far && !wasFar) feel(MobileHaptics.TICK)
        return pulled - before
    }

    // A list on the sheet pulls it down once it stands at its own top, and gives it back before it scrolls again.
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
        if (source == NestedScrollSource.UserInput && pulled > 0f && available.y < 0f) Offset(0f, pull(available.y)) else Offset.Zero

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
        if (source == NestedScrollSource.UserInput && available.y > 0f) Offset(0f, pull(available.y)) else Offset.Zero

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (pulled <= 0f) return Velocity.Zero
        letGo(available.y)
        return available
    }

    suspend fun open() {
        snapshotFlow { height > 0 }.first { it }
        shown.animateTo(1f, tween(MotionPrefs.partMs(MotionPrefs.Part.PAGES, IN_MS), easing = LinearOutSlowInEasing))
    }

    /** Something was picked on it: the sheet is gone and that is done, both at once. */
    fun pick(then: () -> Unit) {
        if (closing) return
        closing = true
        onGone()
        then()
    }

    private val outMs: Int get() = MotionPrefs.partMs(MotionPrefs.Part.PAGES, OUT_MS)

    fun close() {
        if (closing) return
        closing = true
        scope.launch {
            shown.animateTo(0f, tween(outMs, easing = FastOutLinearInEasing))
            onGone()
        }
    }

    suspend fun letGo(velocity: Float) {
        if (far || (pulled > 0f && velocity > FLING_PX)) close()
        else animate(pulled, 0f, animationSpec = tween(outMs)) { v, _ -> pulled = v }
    }

    private companion object {
        const val IN_MS = 180
        const val OUT_MS = 140
        const val CLOSE_SHARE = 0.25f
        const val FLING_PX = 1500f
    }
}

private const val SCRIM = 0.5f
private const val HEIGHT_SHARE = 0.85f

/** A phone on its side is low: the sheet takes all but the clock. */
private const val LOW_SHARE = 0.93f
private val LowWindow = 480.dp

/**
 * A sheet from the bottom edge over a dimmed page; in the light look the page stays as it is and a line parts them. Tapping outside, Back or a pull down from anywhere on it closes it.
 * [content] gets `close`: it takes the sheet away and does what was picked.
 */
@Composable
internal fun MobileSheet(
    title: String?,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.(close: (() -> Unit) -> Unit) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val feel = rememberTouch()
    val motion = remember { SheetMotion(scope, feel, onDismiss) }
    LaunchedEffect(motion) { motion.open() }
    Dialog(
        onDismissRequest = { motion.close() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        val view = LocalView.current
        val light = LocalStagePalette.current.isLight
        val isPlain = DevicePerf.lite
        SideEffect {
            window?.setDimAmount(0f)
            window?.setWindowAnimations(0)
            // The sheet lies under the system's buttons: they take its colours, not the dimmed page's.
            window?.let { WindowCompat.getInsetsController(it, view) }?.run {
                isAppearanceLightNavigationBars = light
                // Nothing is dimmed: the clock stands on the page's own colour.
                if (isPlain) isAppearanceLightStatusBars = light
            }
        }
        BoxWithConstraints(
            Modifier.fillMaxSize().draggable(
                rememberDraggableState { motion.pull(it) }, Orientation.Vertical, onDragStopped = { velocity -> motion.letGo(velocity) },
            ),
        ) {
            Box(
                Modifier.fillMaxSize()
                    // Dark at once and light at once: fading the whole window costs more than the sheet itself.
                    .then(if (isPlain || motion.closing) Modifier else Modifier.background(Color.Black.copy(alpha = SCRIM)))
                    .clickable(remember { MutableInteractionSource() }, indication = null) { motion.close() },
            )
            val shape = RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)
            Column(
                Modifier.align(Alignment.BottomCenter).imePadding().widthIn(max = 560.dp).fillMaxWidth()
                    .heightIn(max = maxHeight * if (maxHeight < LowWindow) LOW_SHARE else HEIGHT_SHARE)
                    .onSizeChanged { motion.height = it.height }
                    .graphicsLayer {
                        alpha = if (motion.height == 0) 0f else 1f
                        translationY = (1f - motion.shown.value) * motion.height + motion.pulled
                    }
                    .clip(shape).background(LocalStagePalette.current.page).background(StageColors.Ink.copy(alpha = 0.04f))
                    .then(if (isPlain) Modifier.edgeLine(atTop = true) else Modifier)
                    .clickable(remember { MutableInteractionSource() }, indication = null) {}
                    .nestedScroll(motion).navigationBarsPadding(),
            ) {
                SheetHandle(title)
                FeltTouches { content(motion::pick) }
            }
        }
    }
}

@Composable
private fun SheetHandle(title: String?) {
    Column(
        Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(width = 36.dp, height = 4.dp).background(StageColors.Muted.copy(alpha = 0.4f), CircleShape))
        if (title != null) {
            Text(
                title, style = MobileType.Heading, color = StageColors.Text, maxLines = 4, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp),
            )
        }
    }
}

/** A sheet that is one scrolling list. */
@Composable
internal fun MobileListSheet(
    title: String?,
    onDismiss: () -> Unit,
    rows: LazyListScope.(close: (() -> Unit) -> Unit) -> Unit,
) = MobileSheet(title, onDismiss) { close ->
    MobileList(Modifier.fillMaxWidth().weight(1f, fill = false)) { rows(close) }
}

/** Pick one of [options]; the current one is marked. */
@Composable
internal fun <T> MobileChoiceSheet(
    title: String,
    options: List<Pair<T, String>>,
    selected: T?,
    onPick: (T) -> Unit,
    onDismiss: () -> Unit,
    mark: (@Composable (T) -> Unit)? = null,
) = MobileListSheet(title, onDismiss) { close ->
    items(options.size) { i ->
        val (value, label) = options[i]
        MobileCheckRow(label, value == selected, lead = mark?.let { { it(value) } }) { close { onPick(value) } }
    }
}

/** A question with one thing to agree to. */
@Composable
internal fun MobileConfirm(title: String, text: String?, action: String, onConfirm: () -> Unit, onDismiss: () -> Unit) =
    MobileSheet(title, onDismiss) { close ->
        if (text != null) {
            MobileScroll(Modifier.weight(1f, fill = false)) { MobileText(text, MobileType.Body, StageColors.Muted, Modifier.padding(horizontal = 16.dp)) }
        }
        MobileButton(action, { close(onConfirm) }, Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp))
        MobileButton(
            androidx.compose.ui.res.stringResource(tv.own.owntv.R.string.common_cancel), { close {} },
            Modifier.fillMaxWidth().padding(16.dp), filled = false,
        )
    }
