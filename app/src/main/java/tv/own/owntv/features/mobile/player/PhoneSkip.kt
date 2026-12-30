@file:Suppress("FunctionNaming")

package tv.own.owntv.features.mobile.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import tv.own.owntv.R
import tv.own.owntv.core.kino.SkipMode
import tv.own.owntv.features.mobile.kit.MobileChoiceSheet
import tv.own.owntv.features.mobile.kit.MobileRow
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.kit.felt
import tv.own.owntv.player.LocalFilmSkips
import tv.own.owntv.player.SkipFill
import tv.own.owntv.player.SkipsHere
import tv.own.owntv.player.label
import tv.own.owntv.ui.components.OwnTVIcon

/**
 * Leaves the ad or the intro: in the lower right corner of the picture itself, not of the glass around it. While the
 * buttons are up it stands over the time line, lower in a small picture, to keep off the ones in the middle.
 */
@Composable
internal fun PhoneSkip(isUp: Boolean, canShow: Boolean, modifier: Modifier = Modifier) {
    val skips = LocalFilmSkips.current ?: return
    SkipsHere(skips, canShow)
    val part = skips.offer.takeIf { canShow } ?: return
    val whole = stringResource(part.kind.label)
    BoxWithConstraints(modifier.fillMaxSize()) {
        val under = ((maxHeight - maxWidth * PICTURE) / 2).coerceAtLeast(0.dp)
        val isTight = isUp && maxHeight < Roomy
        Box(
            Modifier.align(AbsoluteAlignment.BottomRight)
                .absolutePadding(right = 14.dp, bottom = placeOver(under, isUp, isTight))
                .height(if (isTight) 32.dp else 44.dp).clip(RoundedCornerShape(12.dp)).background(Dark)
                .clickable(role = Role.Button, onClick = felt(action = skips::leave))
                .semantics { contentDescription = whole },
            Alignment.Center,
        ) {
            SkipFill(skips, Color.White.copy(alpha = LIGHT), Modifier.matchParentSize())
            Text(
                stringResource(R.string.skip_now), Modifier.padding(horizontal = 20.dp), style = MobileType.Button,
                color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** From the bottom: over the picture's edge, which has [under] below it, and over the time line when that is there. */
private fun placeOver(under: Dp, isUp: Boolean, isTight: Boolean): Dp {
    val line = when {
        !isUp -> 0.dp
        isTight -> 48.dp
        else -> 60.dp
    }
    return maxOf(under + 12.dp, line)
}

/** The row of a sheet that leads to the choice; only for what has marks. */
@Composable
internal fun SkipRow(onOpen: () -> Unit) {
    val skips = LocalFilmSkips.current ?: return
    if (skips.marks == null) return
    MobileRow(
        stringResource(R.string.skip_tile), onOpen, line = stringResource(skips.mode.label), icon = OwnTVIcon.SKIP_NEXT,
    )
}

/** The setting itself, chosen over the film. */
@Composable
internal fun SkipSheet(onDismiss: () -> Unit) {
    val skips = LocalFilmSkips.current ?: return
    MobileChoiceSheet(
        stringResource(R.string.skip_title), SkipMode.entries.map { it to stringResource(it.label) }, skips.mode,
        skips.choose, onDismiss,
    )
}

private const val PICTURE = 9f / 16
private val Roomy = 280.dp
private const val PANEL = 0xE6181A1D
private val Dark = Color(PANEL)
private const val LIGHT = 0.16f
