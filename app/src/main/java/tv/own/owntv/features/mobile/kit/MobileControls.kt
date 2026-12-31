@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.mobile.kit

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.drawStageGlyph
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.MotionPrefs
import tv.own.owntv.ui.theme.OwnTVTheme
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.isGrey

/** The neutral accent, which the app starts with: white on a dark page, black on a light one. */
internal val neutralAccent: Boolean @Composable get() = OwnTVTheme.colors.primary.isGrey()

/** The accent of the touch interface and what is written on it: a colour only when the viewer picked one. */
internal val mobileAccent: Color @Composable get() = if (neutralAccent) StageColors.Text else OwnTVTheme.colors.primary
internal val onMobileAccent: Color @Composable get() = if (mobileAccent.luminanceIsHigh()) Color.Black else Color.White

private fun Color.luminanceIsHigh() = red * RED_SHARE + green * GREEN_SHARE + blue * BLUE_SHARE > LIGHT_FROM

private const val RED_SHARE = 0.299f
private const val GREEN_SHARE = 0.587f
private const val BLUE_SHARE = 0.114f
private const val LIGHT_FROM = 0.62f

/**
 * An icon with a finger-sized area around it. [mirrored] follows right-to-left writing (back, chevrons). Under a
 * finger it takes the colour [held], if it has one, and keeps it while [lit].
 */
@Composable
internal fun MobileIconButton(
    icon: OwnTVIcon,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = StageColors.Text,
    filled: Boolean = false,
    mirrored: Boolean = false,
    held: Color? = null,
    lit: Boolean = false,
) {
    val touches = remember { MutableInteractionSource() }
    val pressed by touches.collectIsPressedAsState()
    val isHeld = held != null && (pressed || lit)
    val on = movingShare(if (isHeld) 1f else 0f, MotionPrefs.Part.PRESS, HELD_MS)
    val flip = mirrored && LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(
        modifier.size(48.dp).clip(CircleShape).then(if (held == null) Modifier else Modifier.drawBehind { drawCircle(held, alpha = HELD_GROUND * on.value) })
            .clickable(touches, if (held == null) LocalIndication.current else null, role = Role.Button, onClick = felt(MobileHaptics.PRESS, onClick))
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        OwnTVIcon(icon, if (isHeld && held != null) held else tint, Modifier.size(24.dp).graphicsLayer { if (flip) scaleX = -1f }, filled)
    }
}

/** [MobileIconButton] for the rows of a long list: one node that is a place, a button and its sign. */
@Composable
internal fun MobileRowButton(icon: OwnTVIcon, label: String, onClick: () -> Unit, tint: Color) = Spacer(
    Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = felt(MobileHaptics.PRESS, onClick))
        .semantics { contentDescription = label }
        .drawBehind {
            val side = 24.dp.toPx()
            drawStageGlyph(icon, tint, Offset((size.width - side) / 2, (size.height - side) / 2), side)
        },
)

private const val HELD_MS = 90
private const val HELD_GROUND = 0.18f

@Composable
internal fun MobileButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    filled: Boolean = true,
    icon: OwnTVIcon? = null,
    enabled: Boolean = true,
) {
    val accent = mobileAccent
    val ink = if (filled) onMobileAccent else accent
    Row(
        modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(4.dp))
            .then(if (filled) Modifier.background(accent) else Modifier.border(1.5.dp, accent, RoundedCornerShape(4.dp)))
            .graphicsLayer { alpha = if (enabled) 1f else DISABLED }
            .clickable(enabled = enabled, role = Role.Button, onClick = felt(MobileHaptics.PRESS, onClick))
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) OwnTVIcon(icon, ink, Modifier.padding(end = 8.dp).size(20.dp), filled = true)
        Text(label, style = MobileType.Button, color = ink, textAlign = TextAlign.Center)
    }
}

private const val DISABLED = 0.45f
private const val SWITCH_MS = 120

@Composable
internal fun MobileSwitch(on: Boolean) {
    val way = movingShare(if (on) 1f else 0f, MotionPrefs.Part.PRESS, SWITCH_MS)
    val dir = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    Box(
        Modifier.size(width = 48.dp, height = 28.dp).clip(CircleShape)
            .background(if (on) mobileAccent else StageColors.Ink.copy(alpha = 0.18f)).padding(4.dp),
    ) {
        Box(Modifier.graphicsLayer { translationX = dir * way.value * size.width }.size(20.dp).background(if (on) onMobileAccent else Color.White, CircleShape))
    }
}

/** A window too low for the usual sizes: a phone on its side. */
internal val lowWindow: Boolean
    @Composable
    @ReadOnlyComposable
    get() = LocalWindowInfo.current.containerDpSize.height < 480.dp

/** Nothing here, or it failed: a drawing and a sentence in the middle and, when there is one, what to do about it. */
@Composable
internal fun MobileEmpty(text: String, art: MobileArt, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    val low = lowWindow
    Column(
        modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = if (low) 4.dp else 24.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // On its side with large letters the words and the button need all of the height.
        if (!low || LocalDensity.current.fontScale < ROOMY_TYPE) MobileArtwork(art, if (low) 96.dp else 168.dp)
        Text(text, Modifier.padding(top = if (low) 4.dp else 16.dp).widthIn(max = 420.dp), style = MobileType.Body, color = StageColors.Muted, textAlign = TextAlign.Center)
        if (action != null) MobileButton(action, onAction, Modifier.padding(top = if (low) 8.dp else 20.dp))
    }
}

private const val ROOMY_TYPE = 1.2f
private const val PROBLEM_MS = 5_000L

/** A failure said over the page, in its middle. It leaves by itself or at a touch. */
@Composable
internal fun MobileProblem(text: String, art: MobileArt, modifier: Modifier = Modifier, onGone: () -> Unit) {
    val gone by rememberUpdatedState(onGone)
    FeelOnce(MobileHaptics.FAIL)
    LaunchedEffect(text) {
        delay(PROBLEM_MS)
        gone()
    }
    val palette = LocalStagePalette.current
    val shape = RoundedCornerShape(4.dp)
    Column(
        modifier.padding(24.dp).widthIn(max = 320.dp).clip(shape).background(palette.page).border(1.dp, palette.ink.copy(alpha = 0.1f), shape)
            .clickable(onClick = onGone).padding(20.dp).semantics { liveRegion = LiveRegionMode.Assertive },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        MobileArtwork(art, if (lowWindow) 96.dp else 144.dp)
        Text(text, Modifier.padding(top = 12.dp), style = MobileType.Body, color = StageColors.Text, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun MobileLoading(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().padding(48.dp), contentAlignment = Alignment.Center) {
        tv.own.owntv.ui.components.OwnTVSpinner(sizeDp = 40, color = mobileAccent)
    }
}
