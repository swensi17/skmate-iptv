@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.mobile.kit

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import tv.own.owntv.R
import tv.own.owntv.features.mobile.MobileWindowNotices
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.MotionPrefs
import tv.own.owntv.ui.theme.StageColors

/** Longer rows part the name from what stands at the other end of it. */
internal val RowsWidth = 840.dp

/** Fields to type in: a wider one is only emptier. */
internal val FormWidth = 560.dp

/**
 * The bar at the top of a page: the way back, its name and what can be done on it. With [onClose] the way out is a
 * cross at the far end, as high as the name, and the name stands where a section's does.
 */
@Composable
internal fun MobileTopBar(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    onClose: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = if (onBack == null) 16.dp else 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) MobileIconButton(OwnTVIcon.BACK, stringResource(R.string.common_back), onBack, mirrored = true)
        MobileFitText(
            title, if (onBack == null) MobileType.Title else MobileType.Heading, StageColors.Text, Modifier.weight(1f).padding(horizontal = 4.dp), least = 13.sp,
        )
        actions()
        if (onClose != null) MobileIconButton(OwnTVIcon.CLOSE, stringResource(R.string.content_close), onClose)
    }
}

/**
 * A page of its own over the whole window, clear of the system bars, the camera hole and the keyboard. A swipe
 * takes it off unless [swipes] is false; without [slides] Back only changes what is on it. On a tablet its rows
 * are no wider than [widest].
 */
@Composable
internal fun MobileFullPage(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    swipes: Boolean = true,
    slides: Boolean = true,
    widest: Dp = Dp.Unspecified,
    content: @Composable () -> Unit,
) = SwipeBack(swipes, slides, onBack) { back -> PageGround(widest, bar = { MobileTopBar(title, onBack = back.takeUnless { LocalPagePlace.current.tab }, actions = actions) }, content) }

@Composable
private fun PageGround(widest: Dp, bar: @Composable () -> Unit, content: @Composable () -> Unit) = Column(
    Modifier.fillMaxSize().background(LocalStagePalette.current.page).swallowTouches().windowInsetsPadding(WindowInsets.safeDrawing),
) {
    bar()
    Box(Modifier.align(Alignment.CenterHorizontally).weight(1f).widthIn(max = widest).fillMaxWidth()) { content() }
}

private const val RISE_MS = 150
private const val SINK_MS = 140

/** A page on its way up from the bottom edge or back down; [away] of its height is still to go. */
@Stable
internal class RiseMotion(private val scope: CoroutineScope, enters: Boolean, private val onGone: () -> Unit) {
    private val place = Animatable(if (enters && MotionPrefs.layerMs(RISE_MS) > 0) 1f else 0f)
    private var leaving = false
    val away: Float get() = place.value

    suspend fun come() {
        place.animateTo(0f, tween(MotionPrefs.layerMs(RISE_MS), easing = LinearOutSlowInEasing))
    }

    /** Something was picked on it: the page is gone and that is done, both at once. */
    fun pick(then: () -> Unit) {
        if (leaving) return
        leaving = true
        onGone()
        then()
    }

    fun leave() {
        if (leaving) return
        leaving = true
        scope.launch {
            place.animateTo(1f, tween(MotionPrefs.layerMs(SINK_MS), easing = FastOutLinearInEasing))
            onGone()
        }
    }
}

@Composable
private fun rememberRise(enters: Boolean, onGone: () -> Unit): RiseMotion {
    val scope = rememberCoroutineScope()
    val gone by rememberUpdatedState(onGone)
    val motion = remember { RiseMotion(scope, enters) { gone() } }
    LaunchedEffect(motion) { motion.come() }
    return motion
}

/** A page that comes up from the bottom among the ones opened: its name, and a cross to put it away. A swipe does too. */
@Composable
internal fun MobileRisingPage(title: String, onGone: () -> Unit, widest: Dp = Dp.Unspecified, content: @Composable () -> Unit) {
    val place = LocalPagePlace.current
    val motion = rememberRise(place.enters, onGone)
    BackHandler(enabled = place.top) { motion.leave() }
    Rising(motion, title, onGone, widest, content)
}

/**
 * The same page over the whole window, the tabs and the player's strip included. [content] gets `close`: it takes the
 * page away and does what was picked.
 */
@Composable
internal fun MobileRisingWindow(title: String, onGone: () -> Unit, widest: Dp = Dp.Unspecified, content: @Composable (close: (() -> Unit) -> Unit) -> Unit) {
    val motion = rememberRise(enters = true, onGone)
    Dialog(onDismissRequest = { motion.leave() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        val window = (view.parent as? DialogWindowProvider)?.window
        val light = LocalStagePalette.current.isLight
        SideEffect {
            window?.setDimAmount(0f)
            window?.setWindowAnimations(0)
            window?.let { WindowCompat.getInsetsController(it, view) }?.run {
                isAppearanceLightNavigationBars = light
                isAppearanceLightStatusBars = light
            }
        }
        Box(Modifier.fillMaxSize()) {
            Rising(motion, title, onGone, widest) { content(motion::pick) }
            MobileWindowNotices(Modifier.align(Alignment.TopCenter))
        }
    }
}

@Composable
private fun Rising(motion: RiseMotion, title: String, onGone: () -> Unit, widest: Dp, content: @Composable () -> Unit) {
    val place = LocalPagePlace.current
    Box(Modifier.fillMaxSize().graphicsLayer { translationY = motion.away * size.height }) {
        // It has come from below: the sideways motion of a page is only for the finger that takes it off.
        CompositionLocalProvider(LocalPagePlace provides PagePlace(enters = false, place.top, cover = place.cover) { motion.away == 0f }) {
            SwipeBack(swipes = true, slides = false, onGone) { PageGround(widest, bar = { MobileTopBar(title, onClose = { motion.leave() }) }, content) }
        }
    }
}
