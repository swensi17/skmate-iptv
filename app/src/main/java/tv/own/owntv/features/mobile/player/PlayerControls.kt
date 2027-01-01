@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.mobile.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.features.mobile.MobilePlayback
import tv.own.owntv.features.mobile.engine
import tv.own.owntv.features.mobile.kit.FeelOnce
import tv.own.owntv.features.mobile.kit.MobileArt
import tv.own.owntv.features.mobile.kit.MobileArtwork
import tv.own.owntv.features.mobile.kit.MobileButton
import tv.own.owntv.features.mobile.kit.MobileHaptics
import tv.own.owntv.features.mobile.kit.MobileIconButton
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.kit.mobileAccent
import tv.own.owntv.features.mobile.kit.onMobileAccent
import tv.own.owntv.player.LocalFilmSkips
import tv.own.owntv.player.errorHeadline
import tv.own.owntv.player.label
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.formatTimestamp

private const val SECOND_MS = 1_000L
private const val HINT_MS = 700L

/** Everything drawn over the picture: the buttons, the hint of a gesture, an error. */
@Composable
internal fun PlayerControls(playback: MobilePlayback, state: PlayerState, onBack: () -> Unit, onFull: () -> Unit) {
    val engine = playback.engine()
    val playing by engine.isPlaying.collectAsStateWithLifecycle()
    val error by engine.error.collectAsStateWithLifecycle()
    HideEffects(state, playing)
    val dp = LocalDensity.current
    var high by remember { mutableStateOf(0.dp) }
    var bar by remember { mutableStateOf(UsualBar) }
    val place = KeyPlace(high, bar, state.controls)
    val canOffer = state.canOffer && error == null
    val next = rememberPhoneNext(engine, playback.live)
    val isNext = canOffer && next.stands
    val isOffered = isNext || (canOffer && LocalFilmSkips.current?.offer != null)
    val hasFailed = error != null
    Box(Modifier.fillMaxSize().onSizeChanged { high = with(dp) { it.height.toDp() } }) {
        // Under the list of channels they would only show through it.
        PlayerCover(
            (state.controls && !state.channels) || hasFailed, cutout(state.full),
            top = { TopButtons(playback, state, onBack, it) },
            middle = { MiddleButtons(playback, state, it.over(isOffered, place), isLow = isOffered && place.lift > 0.dp) },
            bottom = { BottomButtons(playback, state, onFull, it.onSizeChanged { size -> bar = with(dp) { size.height.toDp() } }) },
            hasFailed = hasFailed,
        )
        PhoneSkip(place, canShow = canOffer && !isNext, Modifier.windowInsetsPadding(cutout(state.full)))
        if (isNext) PhoneNext(next, place, Modifier.windowInsetsPadding(cutout(state.full)))
        if (hasFailed) PlayerError(playback, Modifier.align(Alignment.Center))
        state.hint?.let { PlayerHintView(it, Modifier.align(Alignment.Center)) }
    }
}

@Composable
private fun HideEffects(state: PlayerState, playing: Boolean) {
    LaunchedEffect(state.controls, state.touched, playing) {
        // Paused, the buttons stay: the way back to playing must be in sight.
        if (state.controls && playing) {
            delay(ScreenPrefs.hideSecs * SECOND_MS)
            state.showControls(false)
        }
    }
    LaunchedEffect(state.gestures) {
        delay(HINT_MS)
        state.clearHint()
    }
}

/** The buttons over the picture step up where a key stands in the bottom corner. */
private fun Modifier.over(key: Boolean, place: KeyPlace): Modifier = if (key) offset(y = -place.lift) else this

@Composable
private fun cutout(full: Boolean): WindowInsets = if (full) WindowInsets.displayCutout else WindowInsets(0, 0, 0, 0)

@Composable
private fun TopButtons(playback: MobilePlayback, state: PlayerState, onBack: () -> Unit, modifier: Modifier) {
    val titles = playback.titles()
    val sounds by playback.engine().audioCount.collectAsStateWithLifecycle()
    Row(modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
        MobileIconButton(
            if (state.full) OwnTVIcon.BACK else OwnTVIcon.CHEVRON_DOWN, stringResource(R.string.common_back), onBack,
            tint = Color.White, mirrored = state.full,
        )
        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            if (state.full) {
                Text(titles.title, style = MobileType.Row, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                titles.line?.let {
                    Text(it, style = MobileType.Line, color = PlayerQuiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (playback.live && state.full) {
            MobileIconButton(
                OwnTVIcon.LIST, stringResource(R.string.content_channel_overlay_title), { state.channels = true }, tint = Color.White,
            )
        }
        if (sounds > 1) {
            MobileIconButton(OwnTVIcon.AUDIO, stringResource(R.string.player_tool_audio), { state.sheet = PlayerSheet.AUDIO }, tint = Color.White)
        }
        if (state.canTurn) {
            MobileIconButton(OwnTVIcon.ROTATE, stringResource(R.string.tel_turn), { state.sheet = PlayerSheet.TURN }, tint = Color.White)
        }
        MobileIconButton(OwnTVIcon.MORE, stringResource(R.string.common_nav_more), { state.sheet = PlayerSheet.MORE }, tint = Color.White)
    }
}

@Composable
private fun MiddleButtons(playback: MobilePlayback, state: PlayerState, modifier: Modifier, isLow: Boolean) {
    val engine = playback.engine()
    val nav by engine.nav.collectAsStateWithLifecycle()
    val winds = engine.seekable || state.rewinds
    // Back on the left and forward on the right in every language, as the time line runs.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.canZap || nav.hasPrev) {
                MobileIconButton(
                    OwnTVIcon.SKIP_PREVIOUS, stringResource(R.string.player_previous_channel_in_list),
                    { state.touch(); if (playback.live) playback.models.live.zap(-1) else engine.previous() }, RoundShade, tint = Color.White, filled = true,
                )
            }
            if (winds) {
                MobileIconButton(OwnTVIcon.SEEK_BACK, stringResource(R.string.player_skip_back), { state.touch(); state.step(-1) }, RoundShade, tint = Color.White)
            }
            Box(Modifier.background(mobileAccent.copy(alpha = 0.9f), RoundedCornerShape(4.dp)).padding(if (isLow) 0.dp else 6.dp)) { PlayButton(playback, onMobileAccent, state::touch) }
            if (winds) {
                MobileIconButton(OwnTVIcon.SEEK_FORWARD, stringResource(R.string.player_skip_forward), { state.touch(); state.step(1) }, RoundShade, tint = Color.White)
            }
            if (state.canZap || nav.hasNext) {
                MobileIconButton(
                    OwnTVIcon.SKIP_NEXT, stringResource(R.string.player_next_channel_in_list),
                    { state.touch(); if (playback.live) playback.models.live.zap(1) else engine.next() }, RoundShade, tint = Color.White, filled = true,
                )
            }
        }
    }
}

@Composable
private fun BottomButtons(playback: MobilePlayback, state: PlayerState, onFull: () -> Unit, modifier: Modifier) {
    Row(modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { PlayerTimeline(playback, state) }
        MobileIconButton(
            if (state.full) OwnTVIcon.PIP else OwnTVIcon.EXPAND,
            stringResource(if (state.full) R.string.player_tool_mini else R.string.multiview_tile_fullscreen), onFull, tint = Color.White,
        )
    }
}

@Composable
internal fun PlayerError(playback: MobilePlayback, modifier: Modifier) {
    val engine = playback.engine()
    val error by engine.error.collectAsStateWithLifecycle()
    val info by engine.errorInfo.collectAsStateWithLifecycle()
    val failure = error ?: return
    FeelOnce(MobileHaptics.FAIL)
    val big = LocalDensity.current.fontScale
    BoxWithConstraints(modifier) {
        // The small picture of an upright phone keeps its room for the words and the button.
        val art = when {
            maxHeight >= 300.dp * big -> 144.dp
            maxHeight >= 195.dp * big -> 64.dp
            else -> null
        }
        Column(Modifier.align(Alignment.Center).padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (art != null) Box(Modifier.padding(bottom = 8.dp)) { MobileArtwork(MobileArt.SIGNAL, art) }
            Text(
                if (withoutNetwork(atOnce = true)) stringResource(R.string.player_error_title_internet) else errorHeadline(failure, info?.reason, playback.live),
                style = MobileType.Body, color = Color.White,
                textAlign = TextAlign.Center, maxLines = 4, overflow = TextOverflow.Ellipsis,
            )
            MobileButton(stringResource(R.string.common_retry), engine::retry, Modifier.padding(top = 12.dp), icon = OwnTVIcon.REFRESH)
        }
    }
}

@Composable
private fun PlayerHintView(hint: PlayerHint, modifier: Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(4.dp)).background(PlayerShade).padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (hint) {
            is PlayerHint.Level -> {
                OwnTVIcon(hint.icon, Color.White, Modifier.size(22.dp))
                Box(Modifier.padding(start = 12.dp).width(120.dp).height(4.dp).background(Color.White.copy(alpha = 0.25f), CircleShape)) {
                    Box(Modifier.fillMaxWidth(hint.share).height(4.dp).background(mobileAccent, CircleShape))
                }
            }
            is PlayerHint.Wind -> Text(windText(hint), style = MobileType.Heading, color = Color.White)
            is PlayerHint.Channel -> {
                OwnTVIcon(if (hint.next) OwnTVIcon.SKIP_NEXT else OwnTVIcon.SKIP_PREVIOUS, Color.White, Modifier.size(22.dp), filled = true)
                Text(
                    hint.name, style = MobileType.Row, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 12.dp).widthIn(max = 220.dp),
                )
            }
            is PlayerHint.Zoom -> Text(hint.mode.label(), style = MobileType.Row, color = Color.White)
        }
    }
}

@Composable
private fun windText(hint: PlayerHint.Wind): String {
    val sign = if (hint.deltaMs < 0) "\u2212" else "+"
    val by = sign + formatTimestamp(kotlin.math.abs(hint.deltaMs))
    return hint.targetMs?.let { "${formatTimestamp(it)}  $by" } ?: by
}
