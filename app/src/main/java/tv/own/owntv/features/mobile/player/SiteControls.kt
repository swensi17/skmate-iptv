@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.player

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.core.player.PlayerControl
import tv.own.owntv.features.mobile.kit.MobileIconButton
import tv.own.owntv.features.mobile.kit.MobileListSheet
import tv.own.owntv.features.mobile.kit.MobileRow
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.kit.mobileAccent
import tv.own.owntv.features.mobile.kit.onMobileAccent
import tv.own.owntv.player.LocalFilmSkips
import tv.own.owntv.player.SiteEngine
import tv.own.owntv.player.label
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.endlessMarquee
import tv.own.owntv.ui.components.formatTimestamp
import tv.own.owntv.ui.components.marqueeOverflow

private const val SECOND_MS = 1_000L
private const val PALE = 0.35f

/** The phone player's buttons over the clip of a site, which has no [MobilePlayback] of its own. */
@Composable
internal fun SiteControls(engine: SiteEngine, onBack: () -> Unit) {
    val playing by engine.isPlaying.collectAsStateWithLifecycle()
    var isUp by remember { mutableStateOf(true) }
    var touched by remember { mutableIntStateOf(0) }
    var sheet by remember { mutableStateOf<PlayerSheet?>(null) }
    val touch: () -> Unit = { touched++ }
    LaunchedEffect(isUp, touched, playing, sheet) {
        // Paused, the buttons stay: the way back to playing must be in sight.
        if (isUp && playing && sheet == null) {
            delay(ScreenPrefs.hideSecs * SECOND_MS)
            isUp = false
        }
    }
    val dp = LocalDensity.current
    var high by remember { mutableStateOf(0.dp) }
    var bar by remember { mutableStateOf(UsualBar) }
    val place = KeyPlace(high, bar, isUp)
    val isOffered = sheet == null && LocalFilmSkips.current?.offer != null
    Box(Modifier.fillMaxSize().onSizeChanged { high = with(dp) { it.height.toDp() } }.clickable(remember { MutableInteractionSource() }, indication = null) { isUp = !isUp }) {
        PlayerCover(
            isUp, WindowInsets.safeDrawing,
            top = { TopButtons(engine, onBack, { sheet = PlayerSheet.MORE }, it) },
            middle = { MiddleButtons(engine, touch, if (isOffered) it.offset(y = -place.lift) else it) },
            bottom = { ClipLine(engine, touch, it.onSizeChanged { size -> bar = with(dp) { size.height.toDp() } }) },
        )
        PhoneSkip(place, canShow = sheet == null, Modifier.windowInsetsPadding(WindowInsets.safeDrawing))
    }
    SiteSheet(engine, sheet) { sheet = it }
}

@Composable
private fun SiteSheet(engine: SiteEngine, sheet: PlayerSheet?, onSheet: (PlayerSheet?) -> Unit) {
    val now by rememberUpdatedState(sheet)
    val close = { onSheet(null) }
    when (sheet) {
        PlayerSheet.SKIPS -> SkipSheet(close)
        PlayerSheet.MORE -> MoreSheet(engine, { if (now == PlayerSheet.MORE) onSheet(null) }) { onSheet(it) }
        PlayerSheet.SPEED -> SpeedSheet(engine, close)
        PlayerSheet.ZOOM -> ZoomSheet(engine, close)
        PlayerSheet.SLEEP -> SleepSheet(close)
        else -> Unit
    }
}

@Composable
private fun TopButtons(engine: SiteEngine, onBack: () -> Unit, onMore: () -> Unit, modifier: Modifier) {
    val meta by engine.currentMeta.collectAsStateWithLifecycle()
    Row(modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
        MobileIconButton(OwnTVIcon.BACK, stringResource(R.string.common_back), onBack, tint = Color.White, mirrored = true)
        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            Text(meta.title.orEmpty(), Modifier.endlessMarquee(), style = MobileType.Row, color = Color.White, maxLines = 1, overflow = marqueeOverflow(true))
            meta.subtitle?.let {
                Text(it, style = MobileType.Line, color = PlayerQuiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        MobileIconButton(OwnTVIcon.MORE, stringResource(R.string.common_nav_more), onMore, tint = Color.White)
    }
}

@Composable
private fun MiddleButtons(engine: SiteEngine, onTouch: () -> Unit, modifier: Modifier) {
    val playing by engine.isPlaying.collectAsStateWithLifecycle()
    val step by engine.seekStepMs.collectAsStateWithLifecycle()
    val isInList by engine.isInList.collectAsStateWithLifecycle()
    val nav by engine.nav.collectAsStateWithLifecycle()
    // Back on the left and forward on the right in every language, as the time line runs.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(modifier, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            if (isInList) {
                SideButton(OwnTVIcon.SKIP_PREVIOUS, R.string.settings_remote_button_previous, nav.hasPrev, engine::previous)
            } else {
                MobileIconButton(OwnTVIcon.SEEK_BACK, stringResource(R.string.player_skip_back), { onTouch(); engine.seekBy(-step) }, RoundShade, tint = Color.White)
            }
            Box(Modifier.background(mobileAccent.copy(alpha = 0.9f), RoundedCornerShape(4.dp)).padding(6.dp)) {
                MobileIconButton(
                    if (playing) OwnTVIcon.PAUSE else OwnTVIcon.PLAY,
                    stringResource(if (playing) R.string.home_trending_pause else R.string.home_trending_play),
                    { onTouch(); engine.togglePlayPause() }, tint = onMobileAccent, filled = true,
                )
            }
            if (isInList) {
                SideButton(OwnTVIcon.SKIP_NEXT, R.string.settings_remote_button_next, nav.hasNext, engine::next)
            } else {
                MobileIconButton(OwnTVIcon.SEEK_FORWARD, stringResource(R.string.player_skip_forward), { onTouch(); engine.seekBy(step) }, RoundShade, tint = Color.White)
            }
        }
    }
}

/** To the clip beside this one; at the end of the list it is pale and does nothing. */
@Composable
private fun SideButton(icon: OwnTVIcon, @StringRes label: Int, isOn: Boolean, onClick: () -> Unit) =
    MobileIconButton(icon, stringResource(label), { if (isOn) onClick() }, RoundShade, tint = Color.White.copy(alpha = if (isOn) 1f else PALE), filled = true)

@Composable
private fun ClipLine(engine: SiteEngine, onTouch: () -> Unit, modifier: Modifier) {
    val duration by engine.duration.collectAsStateWithLifecycle()
    val position by engine.position.collectAsStateWithLifecycle()
    var aimed by remember { mutableStateOf<Float?>(null) }
    if (duration <= 0L) return
    val share = aimed ?: (position.toFloat() / duration)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(formatTimestamp((share * duration).toLong()), style = MobileType.Line, color = Color.White)
            Scrubber(
                share, 0f, Modifier.weight(1f).padding(horizontal = 10.dp),
                onAim = {
                    aimed = it
                    onTouch()
                },
                onLand = { landed ->
                    engine.seekBy((landed * engine.duration.value).toLong() - engine.position.value)
                    aimed = null
                },
            )
            Text(formatTimestamp(duration), style = MobileType.Line, color = Color.White)
        }
    }
}

@Composable
private fun MoreSheet(engine: SiteEngine, onDismiss: () -> Unit, onPick: (PlayerSheet) -> Unit) {
    val meta by engine.currentMeta.collectAsStateWithLifecycle()
    val zoom by engine.zoomMode.collectAsStateWithLifecycle()
    val speed by engine.speed.collectAsStateWithLifecycle()
    val volume by engine.volume.collectAsStateWithLifecycle()
    val zoomLabel = zoom.label()
    MobileListSheet(meta.title, onDismiss) { close ->
        if (PlayerControl.SPEED !in engine.absent) {
            item { MobileRow(stringResource(R.string.player_tool_speed), { close { onPick(PlayerSheet.SPEED) } }, line = "${speed}x", icon = OwnTVIcon.MOTION) }
        }
        item { SkipRow { close { onPick(PlayerSheet.SKIPS) } } }
        item { MobileRow(stringResource(R.string.player_tool_aspect), { close { onPick(PlayerSheet.ZOOM) } }, line = zoomLabel, icon = OwnTVIcon.ASPECT) }
        // One that begins without sound is a rare site's: the phone's own keys do the rest.
        if (volume == 0) {
            item { MobileRow(stringResource(R.string.player_unmute), { close(engine::toggleMute) }, icon = OwnTVIcon.AUDIO) }
        }
        item { MobileRow(stringResource(R.string.player_sleep_timer), { close { onPick(PlayerSheet.SLEEP) } }, icon = OwnTVIcon.BEDTIME) }
    }
}
