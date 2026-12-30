@file:Suppress("MaxLineLength")

package tv.own.owntv.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.tv.material3.Text
import tv.own.owntv.BuildConfig
import tv.own.owntv.R
import tv.own.owntv.features.mobile.kit.MobileIconButton
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.ui.stage.StageButton
import tv.own.owntv.ui.stage.StageKeyHints
import tv.own.owntv.ui.stage.StageProgress
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.gradientWash
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.mpxSp
import tv.own.owntv.ui.theme.stageAccent
import tv.own.owntv.ui.theme.stageText

/** The trailer's controls on the TV: what it is at the top, play, the time and the keys at the bottom. */
@Suppress("LongParameterList")
@Composable
internal fun BoxScope.trailerHud(
    reel: TrailerReel,
    title: String?,
    isFilm: Boolean,
    alpha: () -> Float,
    play: FocusRequester,
    onPress: () -> Unit,
) {
    Column(
        Modifier.align(Alignment.TopStart).fillMaxWidth().height(TOP.mpx).graphicsLayer { this.alpha = alpha() }
            .gradientWash(true, 0f to Wash, 1f to Wash.copy(alpha = 0f))
            .padding(horizontal = EDGE.mpx, vertical = 56.mpx),
    ) {
        if (!isFilm) {
            Text(
                stringResource(R.string.home_trending_trailer).uppercase(Locale.current.platformLocale),
                style = stageText(EYEBROW, BOLD, TRACKING.em), color = stageAccent.accent, maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!title.isNullOrBlank()) {
            Text(
                title, Modifier.padding(top = 8.mpx), style = stageText(NAME, BOLD, (-1).mpxSp),
                color = StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
    Column(
        Modifier.align(Alignment.BottomStart).fillMaxWidth().height(BOTTOM.mpx).graphicsLayer { this.alpha = alpha() }
            .gradientWash(true, 0f to Wash.copy(alpha = 0f), 1f to Wash)
            .padding(start = EDGE.mpx, end = EDGE.mpx, bottom = 44.mpx),
        verticalArrangement = Arrangement.Bottom,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(28.mpx)) {
            StageButton(
                text = null, round = true, iconFilled = true, icon = playIcon(reel),
                onClick = {
                    onPress()
                    reel.flip()
                },
                modifier = Modifier.focusRequester(play),
            )
            trackOf(reel, Modifier.weight(1f))
            Text(
                timeOf(reel), style = stageText(TIME, SEMI).copy(fontFeatureSettings = "tnum"),
                color = StageColors.Text,
            )
            reel.quality?.takeIf { BuildConfig.DEV_TOOLS }?.let {
                Text(it.name, style = stageText(EYEBROW, SEMI), color = StageColors.Muted)
            }
        }
        StageKeyHints(
            listOf(
                stringResource(R.string.common_ok) to playName(reel),
                "◀ ▶" to stringResource(R.string.player_trailer_skip),
                stringResource(R.string.common_back) to stringResource(R.string.player_trailer_exit),
            ),
            Modifier.padding(top = 22.mpx, start = 4.mpx),
        )
    }
}

/** The same for a finger: what it is and the way out at the top, play and the time at the bottom. */
@Composable
internal fun BoxScope.trailerTouchHud(
    reel: TrailerReel,
    title: String?,
    alpha: () -> Float,
    onTouch: () -> Unit,
    onExit: () -> Unit,
) {
    Row(
        Modifier.align(Alignment.TopStart).fillMaxWidth().graphicsLayer { this.alpha = alpha() }
            .gradientWash(true, 0f to Wash, 1f to Wash.copy(alpha = 0f)).clearOf(WindowInsetsSides.Top).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title ?: stringResource(R.string.home_trending_trailer), Modifier.weight(1f).padding(horizontal = 12.dp),
            style = MobileType.Title, color = StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        MobileIconButton(OwnTVIcon.CLOSE, stringResource(R.string.content_close), onExit)
    }
    Row(
        Modifier.align(Alignment.BottomStart).fillMaxWidth().graphicsLayer { this.alpha = alpha() }
            .gradientWash(true, 0f to Wash.copy(alpha = 0f), 1f to Wash).clearOf(WindowInsetsSides.Bottom)
            .padding(start = 8.dp, end = 20.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        val press = {
            onTouch()
            reel.flip()
        }
        MobileIconButton(playIcon(reel), playName(reel), press, filled = true)
        Box(Modifier.weight(1f).touched(reel, onTouch), Alignment.Center) { trackOf(reel, Modifier.fillMaxWidth()) }
        Text(timeOf(reel), style = MobileType.Line.copy(fontFeatureSettings = "tnum"), color = StageColors.Text)
    }
}

/** Over a player with buttons of its own: only the way out. */
@Composable
internal fun BoxScope.trailerTouchClose(onExit: () -> Unit) = Box(
    Modifier.align(Alignment.TopEnd).clearOf(WindowInsetsSides.Top).padding(8.dp),
) { MobileIconButton(OwnTVIcon.CLOSE, stringResource(R.string.content_close), onExit, filled = true) }

/** Not under the camera or the system's bars at this [edge] and the sides. */
@Composable
private fun Modifier.clearOf(edge: WindowInsetsSides): Modifier =
    windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + edge))

/** A finger on the line of the time, high enough to hit, goes to that place. */
private fun Modifier.touched(reel: TrailerReel, onTouch: () -> Unit): Modifier = height(TRACK_TALL.dp).pointerInput(reel) {
    awaitEachGesture {
        val down = awaitFirstDown()
        fun go(x: Float) {
            onTouch()
            reel.goTo(x / size.width * reel.length)
        }
        go(down.position.x)
        horizontalDrag(down.id) {
            it.consume()
            go(it.position.x)
        }
    }
}

/** The time runs from the left in every language. */
@Composable
private fun trackOf(reel: TrailerReel, modifier: Modifier) = Box(modifier) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        StageProgress(reel.share, Modifier.fillMaxWidth())
    }
}

private fun playIcon(reel: TrailerReel): OwnTVIcon = if (reel.playing) OwnTVIcon.PAUSE else OwnTVIcon.PLAY

@Composable
private fun playName(reel: TrailerReel): String =
    stringResource(if (reel.playing) R.string.home_trending_pause else R.string.home_trending_play)

@Composable
private fun timeOf(reel: TrailerReel): String =
    stringResource(R.string.player_trailer_progress, clock(reel.second), clock(reel.length))

@Composable
private fun clock(seconds: Float): String = formatTimestamp(seconds.toLong().coerceAtLeast(0) * MS)

private val Wash = Color(red = 5, green = 8, blue = 10, alpha = 219)
private const val TOP = 300
private const val BOTTOM = 260
private const val EDGE = 84
private const val EYEBROW = 15
private const val NAME = 46
private const val TIME = 20
private const val BOLD = 800
private const val SEMI = 700
private const val TRACKING = 0.12f
private const val MS = 1_000L
private const val TRACK_TALL = 48
