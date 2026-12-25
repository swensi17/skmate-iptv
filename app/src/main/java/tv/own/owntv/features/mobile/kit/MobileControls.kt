@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.mobile.kit

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.liveAccent

/** The accent of the touch interface and what is written on it. */
internal val mobileAccent: Color @Composable get() = liveAccent
internal val onMobileAccent: Color @Composable get() = if (liveAccent.luminanceIsHigh()) Color.Black else Color.White

private fun Color.luminanceIsHigh() = red * RED_SHARE + green * GREEN_SHARE + blue * BLUE_SHARE > LIGHT_FROM

private const val RED_SHARE = 0.299f
private const val GREEN_SHARE = 0.587f
private const val BLUE_SHARE = 0.114f
private const val LIGHT_FROM = 0.62f

/** An icon with a finger-sized area around it. [mirrored] follows right-to-left writing (back, chevrons). */
@Composable
internal fun MobileIconButton(
    icon: OwnTVIcon,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = StageColors.Text,
    filled: Boolean = false,
    mirrored: Boolean = false,
) {
    val flip = mirrored && LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(
        modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        OwnTVIcon(icon, tint, Modifier.size(24.dp).graphicsLayer { if (flip) scaleX = -1f }, filled)
    }
}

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
        modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp))
            .then(if (filled) Modifier.background(accent) else Modifier.border(1.5.dp, accent, RoundedCornerShape(24.dp)))
            .graphicsLayer { alpha = if (enabled) 1f else DISABLED }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        if (icon != null) OwnTVIcon(icon, ink, Modifier.padding(end = 8.dp).size(20.dp), filled = true)
        Text(label, style = MobileType.Button, color = ink, textAlign = TextAlign.Center)
    }
}

private const val DISABLED = 0.45f

@Composable
internal fun MobileChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val accent = mobileAccent
    Box(
        modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(20.dp))
            .background(if (selected) accent else StageColors.Ink.copy(alpha = 0.07f))
            .clickable(role = Role.Tab, onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label, style = MobileType.Line, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = if (selected) onMobileAccent else StageColors.ItemText,
        )
    }
}

@Composable
internal fun MobileSwitch(on: Boolean) {
    val shift by animateDpAsState(if (on) 20.dp else 0.dp, label = "switch")
    Box(
        Modifier.size(width = 48.dp, height = 28.dp).clip(CircleShape)
            .background(if (on) mobileAccent else StageColors.Ink.copy(alpha = 0.18f)).padding(4.dp),
    ) {
        Box(Modifier.offset(x = shift).size(20.dp).background(if (on) onMobileAccent else Color.White, CircleShape))
    }
}

/** One line of a list or a menu: an icon, a title with a line under it, and what stands at its end. */
@Composable
internal fun MobileRow(
    title: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    line: String? = null,
    icon: OwnTVIcon? = null,
    titleColor: Color = StageColors.Text,
    lineMax: Int = 3,
    end: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) OwnTVIcon(icon, titleColor, Modifier.padding(end = 16.dp).size(22.dp))
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MobileType.Row, color = titleColor, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!line.isNullOrBlank()) {
                Text(
                    line, style = MobileType.Line, color = StageColors.Muted, maxLines = lineMax,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        end()
    }
}

/** The name of a group of rows. */
@Composable
internal fun MobileGroup(title: String) {
    Text(
        title, style = MobileType.Button, color = mobileAccent,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 6.dp),
    )
}

/** Nothing here: a sentence in the middle and, when there is one, what to do about it. */
@Composable
internal fun MobileEmpty(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, style = MobileType.Body, color = StageColors.Muted, textAlign = TextAlign.Center)
        if (action != null) MobileButton(action, onAction, Modifier.padding(top = 20.dp))
    }
}

/** A row of a choice, with a check on the one in use. */
@Composable
internal fun MobileCheckRow(label: String, selected: Boolean, line: String? = null, onClick: () -> Unit) {
    val accent = mobileAccent
    MobileRow(label, onClick, line = line, titleColor = if (selected) accent else StageColors.Text) {
        if (selected) OwnTVIcon(OwnTVIcon.CHECK, accent, Modifier.size(22.dp))
    }
}

@Composable
internal fun MobileLoading(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
        tv.own.owntv.ui.components.OwnTVSpinner(sizeDp = 40)
    }
}
