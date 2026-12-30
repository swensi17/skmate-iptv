package tv.own.owntv.ui.components

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import tv.own.owntv.R
import tv.own.owntv.device.Device
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.ui.stage.chosenFocusRing
import tv.own.owntv.ui.theme.StageRadii
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/** A clip beside the one being played; [waits] says what it is and in how many seconds it begins. */
class ReelSide(val name: String, val picture: String?, @StringRes val waits: Int, val play: () -> Unit)

/** The clips on both sides of one in its list; with [isAuto] the next one begins by itself. */
class ReelSides(val prev: ReelSide?, val next: ReelSide?, val isAuto: Boolean) {
    /** The one that begins by itself at the end. */
    val follows: ReelSide? get() = next?.takeIf { isAuto }
}

/** After a clip: the [next] one over the whole picture, begun in a few seconds, at once with OK, or never. */
@Composable
internal fun upNext(next: ReelSide, hasFailed: Boolean, onExit: () -> Unit) {
    val look = upNextLook()
    val left = secondsTo(next)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val filled by animateFloatAsState(
        ((WAIT_S - left + 1f) / WAIT_S).coerceAtMost(1f), tween(SECOND_MS.toInt(), easing = LinearEasing),
    )
    Box(Modifier.fillMaxSize().background(Color(GROUND)), Alignment.Center) {
        Column(
            Modifier.padding(horizontal = 24.dp).widthIn(max = look.width),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AsyncImage(
                next.picture, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().aspectRatio(WIDE)
                    .clip(RoundedCornerShape(StageRadii.Poster)).background(Color(NO_PICTURE)),
            )
            if (hasFailed) said(stringResource(R.string.kino_clip_blocked), look.type.say, look.sayTop)
            said(stringResource(next.waits, left), look.type.say, if (hasFailed) 6.mpx else look.sayTop)
            Text(
                next.name, Modifier.padding(top = 8.mpx), style = look.type.name, color = Color.White, maxLines = 2,
                overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            )
            Row(Modifier.padding(top = look.keysTop), Arrangement.spacedBy(16.mpx)) {
                val play = Modifier.focusRequester(focus)
                upNextKey(stringResource(R.string.player_play_now), look, next.play, play) { filled }
                upNextKey(stringResource(R.string.common_exit), look, onExit)
            }
        }
    }
}

/** The seconds left; at none the clip begins. Nothing begins while the app is off the screen. */
@Composable
private fun secondsTo(next: ReelSide): Int {
    val play by rememberUpdatedState(next.play)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var left by remember { mutableIntStateOf(WAIT_S) }
    LaunchedEffect(Unit) {
        while (left > 0) {
            delay(SECOND_MS)
            lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.STARTED) }
            if (left == 1) break
            left--
        }
        play()
    }
    return left
}

@Composable
private fun said(text: String, style: TextStyle, top: Dp) = Text(
    text, Modifier.padding(top = top), style = style, color = Color.White.copy(alpha = 0.7f), maxLines = 1,
    overflow = TextOverflow.Ellipsis,
)

/** A plate that is white in focus; [filled] is how much of it the seconds have covered. */
@Composable
private fun upNextKey(
    label: String,
    look: UpNextLook,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    filled: () -> Float = { 0f },
) {
    val touches = remember { MutableInteractionSource() }
    val isFocused by touches.collectIsFocusedAsState()
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val over = if (isFocused) Color.Black.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.16f)
    Box(
        modifier.height(look.key).clip(RoundedCornerShape(StageRadii.Button))
            .background(if (isFocused) Color(PLATE) else Color.White.copy(alpha = 0.12f))
            .drawBehind {
                val wide = size.width * filled()
                drawRect(over, Offset(if (isRtl) size.width - wide else 0f, 0f), Size(wide, size.height))
            }
            .chosenFocusRing(isFocused, StageRadii.Button)
            .clickable(touches, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = look.keySide),
        Alignment.Center,
    ) {
        Text(
            label, style = look.type.label, color = if (isFocused) Color(INK) else Color.White, maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The card's measures: a TV's in design pixels, a phone's in its own. */
private class UpNextLook(
    val width: Dp,
    val sayTop: Dp,
    val keysTop: Dp,
    val key: Dp,
    val keySide: Dp,
    val type: UpNextType,
)

private class UpNextType(val say: TextStyle, val name: TextStyle, val label: TextStyle)

@Composable
private fun upNextLook(): UpNextLook {
    if (!Device.mobile) {
        val type = UpNextType(
            stageText(SAY, SAY_WEIGHT), stageText(NAME, NAME_WEIGHT), stageText(LABEL, LABEL_WEIGHT),
        )
        return UpNextLook(640.mpx, sayTop = 28.mpx, keysTop = 30.mpx, key = 72.mpx, keySide = 34.mpx, type)
    }
    val isLow = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val body = MobileType.Body
    val type = UpNextType(
        body.copy(fontSize = PHONE_SAY.sp),
        body.copy(fontSize = PHONE_NAME.sp, lineHeight = PHONE_LINE.sp, fontWeight = FontWeight.Bold),
        body.copy(fontSize = PHONE_LABEL.sp, fontWeight = FontWeight.SemiBold),
    )
    return UpNextLook(
        width = if (isLow) 260.dp else 340.dp, sayTop = if (isLow) 10.dp else 16.dp,
        keysTop = if (isLow) 12.dp else 18.dp, key = 48.dp, keySide = 20.dp, type,
    )
}

private const val PHONE_SAY = 15
private const val PHONE_NAME = 18
private const val PHONE_LINE = 23
private const val PHONE_LABEL = 16
private const val SAY = 24
private const val SAY_WEIGHT = 500
private const val NAME = 32
private const val NAME_WEIGHT = 700
private const val LABEL = 25
private const val LABEL_WEIGHT = 600
private const val WAIT_S = 5
private const val SECOND_MS = 1_000L
private const val WIDE = 16f / 9f
private const val GROUND = 0xF00C0D0F
private const val NO_PICTURE = 0xFF24272B
private const val PLATE = 0xFFE9EAEC
private const val INK = 0xFF121212
