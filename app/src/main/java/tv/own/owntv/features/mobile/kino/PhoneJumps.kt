@file:Suppress("FunctionNaming")

package tv.own.owntv.features.mobile.kino

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import tv.own.owntv.features.kino.KinoJump
import tv.own.owntv.features.kino.KinoViewModel
import tv.own.owntv.features.kino.jump
import tv.own.owntv.features.mobile.kit.felt
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.StageColors

/** To the beginning, the middle and the end of a long list; the cards go under it. */
@Composable
internal fun PhoneJumps(vm: KinoViewModel, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    Row(
        modifier.shadow(6.dp, Corners).clip(Corners)
            .background(LocalStagePalette.current.page).background(StageColors.ControlFill)
            .border(1.dp, StageColors.Text.copy(alpha = 0.08f), Corners),
    ) {
        KinoJump.entries.forEach { to ->
            val word = stringResource(to.title)
            Box(
                Modifier.size(52.dp, JumpTall)
                    .clickable(role = Role.Button, onClick = felt { scope.launch { vm.jump(to) } })
                    .semantics { contentDescription = word },
                Alignment.Center,
            ) { OwnTVIcon(to.icon, StageColors.Text, Modifier.size(22.dp)) }
        }
    }
}

private val Corners = RoundedCornerShape(4.dp)
private val JumpTall = 44.dp

/** The first cards of a long list stand under the jumps, not behind them. */
internal val UnderJumps = 8.dp + JumpTall + 12.dp
