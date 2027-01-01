@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.live

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import tv.own.owntv.features.live.ChannelsLook
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.kit.felt
import tv.own.owntv.features.mobile.kit.mobileAccent
import tv.own.owntv.features.mobile.player.Dock
import tv.own.owntv.features.mobile.player.DockPrefs
import tv.own.owntv.features.mobile.player.dockFor
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.StageColors

private const val COLUMNS_FROM = 600f
private const val WIDEST_TYPE = 1.3f
private const val CHOSEN_GROUND = 0.14f

/** What a window has room for. Beside its docked channel a tablet has the programme already. */
internal fun looksFor(widthDp: Float, heightDp: Float, fontScale: Float, docks: Boolean): List<ChannelsLook> {
    val isDocked = docks && dockFor(widthDp, heightDp) != Dock.NONE
    val isWide = widthDp >= COLUMNS_FROM * fontScale.coerceIn(1f, WIDEST_TYPE)
    return ChannelsLook.entries.filter { it != ChannelsLook.COLUMNS || (isWide && !isDocked) }
}

internal val phoneLooks: List<ChannelsLook>
    @Composable
    @ReadOnlyComposable
    get() {
        val window = LocalWindowInfo.current.containerDpSize
        return looksFor(window.width.value, window.height.value, LocalDensity.current.fontScale, DockPrefs.on)
    }

/** The look in use: a phone stood upright shows the list where its columns have no room. */
internal fun List<ChannelsLook>.shown(chosen: ChannelsLook): ChannelsLook = if (chosen in this) chosen else ChannelsLook.LIST

/** The switch over the channels: a mark for each look, the one in use with its name. */
@Composable
internal fun MobileLooks(
    looks: List<ChannelsLook>,
    now: ChannelsLook,
    onPick: (ChannelsLook) -> Unit,
    modifier: Modifier = Modifier,
) = Row(modifier, Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
    looks.forEach { look ->
        val isOn = look == now
        val name = stringResource(look.label)
        val ink = if (isOn) mobileAccent else StageColors.Muted
        Row(
            Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(4.dp))
                .then(if (isOn) Modifier.background(mobileAccent.copy(alpha = CHOSEN_GROUND)) else Modifier)
                .selectable(isOn, role = Role.Tab, onClick = felt { onPick(look) })
                .semantics { contentDescription = name }
                .padding(horizontal = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OwnTVIcon(look.icon, ink, Modifier.size(22.dp))
            if (isOn) {
                Text(
                    name, Modifier.padding(start = 8.dp), ink, style = MobileType.Line,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
