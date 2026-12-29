@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.tv.material3.Text
import kotlin.math.roundToInt
import tv.own.owntv.R
import tv.own.owntv.features.mobile.kit.MobileFitText
import tv.own.owntv.features.mobile.kit.MobileHaptics
import tv.own.owntv.features.mobile.kit.MobileIconButton
import tv.own.owntv.features.mobile.kit.MobileScroll
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.kit.felt
import tv.own.owntv.features.mobile.kit.lowWindow
import tv.own.owntv.features.mobile.kit.rememberTouch
import tv.own.owntv.features.mobile.player.PlayButton
import tv.own.owntv.features.mobile.player.titles
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.MotionPrefs
import tv.own.owntv.ui.theme.StageColors

private val PanelShape = RoundedCornerShape(26.dp)

/** The colour of the plate, also what rounds off the picture lying on it. */
@Composable
internal fun mobilePanelColor(): Color {
    val palette = LocalStagePalette.current
    return if (palette.isLight) Color.White else palette.ink.copy(alpha = 0.09f).compositeOver(palette.page)
}

/** The plate the sections and the strip of the player lie on, apart from the edges of the window. */
@Composable
internal fun Modifier.mobilePanel(): Modifier {
    val palette = LocalStagePalette.current
    return shadow(if (palette.isLight) 8.dp else 0.dp, PanelShape).clip(PanelShape).background(mobilePanelColor())
        .border(1.dp, palette.ink.copy(alpha = 0.07f), PanelShape)
}

private const val WIDEST_TABS = 1.3f

/** Wider with a larger system font, or the longest name would not fit. */
internal val sideTabsWidth: Dp
    @Composable
    @ReadOnlyComposable
    get() = 88.dp * LocalDensity.current.fontScale.coerceIn(1f, WIDEST_TABS)

/** The sections under the thumb: touched one by one, or slid over, with the one under the finger lit until it lifts. */
@Composable
internal fun BottomTabs(tabs: List<MobileTab>, selected: MobileTab, onSelect: (MobileTab) -> Unit) {
    val feel = rememberTouch()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var width by remember { mutableIntStateOf(0) }
    var x by remember { mutableFloatStateOf(0f) }
    var aimed by remember { mutableStateOf<MobileTab?>(null) }
    val aim = { at: Float ->
        x = at
        val under = tabs[tabUnder(at, width, tabs.size, rtl)]
        if (under != aimed) feel(MobileHaptics.TICK)
        aimed = under
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp).onSizeChanged { width = it.width }.draggable(
            rememberDraggableState { aim(x + it) }, Orientation.Horizontal, onDragStarted = { aim(it.x) },
            onDragStopped = {
                aimed?.takeIf { it != selected }?.let(onSelect)
                aimed = null
            },
        ),
    ) {
        tabs.forEach { Tab(it, BarRules.icon(it, tabs), it == (aimed ?: selected), { onSelect(it) }, Modifier.weight(1f)) }
    }
}

/** Which of [count] tabs lies [x] from the left edge of a bar [width] wide. */
internal fun tabUnder(x: Float, width: Int, count: Int, rtl: Boolean): Int {
    if (width <= 0) return 0
    val at = (x / width * count).toInt().coerceIn(0, count - 1)
    return if (rtl) count - 1 - at else at
}

/** The same sections at the side, where a window is wider than it is tall. */
@Composable
internal fun SideTabs(tabs: List<MobileTab>, selected: MobileTab, onSelect: (MobileTab) -> Unit) {
    MobileScroll(Modifier.width(sideTabsWidth).padding(horizontal = 6.dp).mobilePanel().padding(vertical = 4.dp)) {
        tabs.forEach { Tab(it, BarRules.icon(it, tabs), it == selected, { onSelect(it) }, Modifier.fillMaxWidth().padding(horizontal = 4.dp)) }
    }
}

@Composable
private fun Tab(tab: MobileTab, icon: OwnTVIcon, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    // The section open is lit, the rest are dimmed: nothing else marks it. One held down lights up and gives a little.
    val touches = remember { MutableInteractionSource() }
    val held by touches.collectIsPressedAsState()
    val ink by animateColorAsState(if (selected || held) StageColors.Text else StageColors.Muted, tween(MotionPrefs.partMs(MotionPrefs.Part.PRESS, LIT_MS)))
    val scale by animateFloatAsState(if (held) HELD_SCALE else 1f, tween(MotionPrefs.partMs(MotionPrefs.Part.PRESS, LIT_MS)))
    val name = stringResource(tab.label)
    Column(
        modifier.heightIn(min = if (BarPrefs.labels) 60.dp else 52.dp).clickable(touches, indication = null, role = Role.Tab, onClick = felt(action = onClick)).semantics { this.selected = selected; if (!BarPrefs.labels) contentDescription = name }
            .graphicsLayer { scaleX = scale; scaleY = scale }.padding(horizontal = 2.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        OwnTVIcon(icon, ink, Modifier.size(26.dp))
        if (BarPrefs.labels) MobileFitText(name, MobileType.Label, ink, Modifier.padding(top = 5.dp), least = 6.sp, align = TextAlign.Center)
    }
}

private const val LIT_MS = 120
private const val HELD_SCALE = 0.92f

/** Between the strip and the sections under it. */
@Composable
internal fun PanelLine() = Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(1.dp).background(LocalStagePalette.current.ink.copy(alpha = 0.1f)))

private const val PICTURE_RATIO = 16f / 9f

/**
 * The player put away: its picture stands in the place this strip keeps for it, see [onSlot]. Swiped up it opens
 * again; down, or off to either side, it closes.
 */
@Composable
internal fun MiniStrip(playback: MobilePlayback, onSlot: (Rect?) -> Unit) {
    val titles = playback.titles()
    val low = lowWindow
    DisposableEffect(Unit) { onDispose { onSlot(null) } }
    val motion = rememberStripMotion(playback)
    Row(
        Modifier.sinksWith(motion).fillMaxWidth().stripTouch(motion).absoluteOffset { IntOffset(motion.aside.roundToInt(), 0) }.graphicsLayer { alpha = motion.alpha }
            .clickable(enabled = !motion.leaving, onClick = felt(action = playback::restore)).padding(end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            // Its whole place, also where it hangs over the edge: cut there, the picture would be squeezed.
            Modifier.padding(horizontal = 12.dp, vertical = if (low) 4.dp else 8.dp).height(if (low) 44.dp else 56.dp).aspectRatio(PICTURE_RATIO)
                .clip(RoundedCornerShape(8.dp)).onGloballyPositioned {
                    // Going down the picture grows smaller with its place: a video is not clipped, it would lie over the sections.
                    val size = it.size.toSize()
                    onSlot(Rect(it.positionInRoot(), size.copy(height = size.height * (1f - motion.sunk))))
                },
        )
        Column(Modifier.weight(1f).padding(horizontal = 4.dp, vertical = 4.dp)) {
            Text(titles.title, style = MobileType.Row, color = StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            titles.line?.let { Text(it, style = MobileType.Line, color = StageColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        PlayButton(playback, StageColors.Text)
        MobileIconButton(OwnTVIcon.CLOSE, stringResource(R.string.content_close), motion::close, held = StageColors.Danger, lit = motion.leaving)
    }
}
