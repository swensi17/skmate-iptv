@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.start

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ProfileEntity
import tv.own.owntv.features.mobile.kit.MobileIconButton
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.kit.WholeRows
import tv.own.owntv.features.mobile.kit.felt
import tv.own.owntv.features.mobile.kit.wholeRow
import tv.own.owntv.features.profiles.ProfilesViewModel
import tv.own.owntv.ui.components.OwnTVAvatar
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.StageColors

/** "Who's watching?" on a phone; [onBack] when the app is still behind it. */
@Composable
internal fun MobileProfileGate(onEnter: (Long) -> Unit, onAddProfile: () -> Unit, onBack: (() -> Unit)? = null) {
    val vm: ProfilesViewModel = koinViewModel()
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    var pinFor by remember { mutableStateOf<ProfileEntity?>(null) }
    var wrong by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(LocalStagePalette.current.page).safeDrawingPadding(), contentAlignment = Alignment.Center) {
        val state = rememberLazyGridState()
        WholeRows(state) {
            LazyVerticalGrid(
                GridCells.Adaptive(132.dp), state = state, contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        stringResource(R.string.profiles_gate_title), style = MobileType.Title, color = StageColors.Text, textAlign = TextAlign.Center,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                }
                items(profiles, key = { it.id }) { profile ->
                    Tile(
                        profile.name, if (profile.pinHash != null) stringResource(R.string.profiles_pin) else null,
                        { if (profile.pinHash != null) { wrong = false; pinFor = profile } else vm.switchTo(profile) { onEnter(profile.id) } },
                    ) { OwnTVAvatar(profile.avatarId, Modifier.size(88.dp), profile.avatarPath.orEmpty()) }
                }
                item {
                    Tile(stringResource(R.string.profiles_add), null, onAddProfile) {
                        Box(Modifier.size(88.dp).background(StageColors.Ink.copy(alpha = 0.08f), CircleShape), contentAlignment = Alignment.Center) {
                            OwnTVIcon(OwnTVIcon.ADD, StageColors.Muted, Modifier.size(32.dp))
                        }
                    }
                }
            }
        }
        if (onBack != null) MobileIconButton(OwnTVIcon.BACK, stringResource(R.string.common_back), onBack, Modifier.align(Alignment.TopStart).padding(4.dp), mirrored = true)
    }
    pinFor?.let { profile ->
        PinSheet(
            stringResource(R.string.profiles_enter_pin, profile.name), problem = if (wrong) stringResource(R.string.profiles_wrong_pin) else null,
            onSubmit = { pin -> if (vm.verifyPin(profile, pin)) vm.switchTo(profile) { onEnter(profile.id) } else wrong = true },
        ) { pinFor = null }
    }
}

@Composable
private fun Tile(name: String, line: String?, onClick: () -> Unit, picture: @Composable () -> Unit) {
    Column(
        Modifier.wholeRow().clip(RoundedCornerShape(16.dp)).clickable(onClick = felt(action = onClick)).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.clip(CircleShape)) { picture() }
        Text(
            name, style = MobileType.Row, color = StageColors.Text, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp),
        )
        if (line != null) Text(line, style = MobileType.Line, color = StageColors.Muted)
    }
}
