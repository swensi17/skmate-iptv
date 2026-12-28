package tv.own.owntv.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.settings.PlayerTile
import tv.own.owntv.core.settings.PlayerTileLayout
import tv.own.owntv.ui.components.OwnTVIcon

/** Settings › Player › Player tiles: the order of the buttons under a channel and which of them show. */
@Suppress("FunctionNaming")
@Composable
fun PlayerTilesPage(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val vm: SettingsViewModel = koinViewModel()
    val player = stringResource(R.string.settings_vp_cat_player)
    val rows = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { rows.requestFocus() } }
    StageFullPage(
        parents = listOf(player),
        title = stringResource(R.string.settings_player_tiles),
        count = "",
        onBack = onBack,
        modifier = modifier,
        rowsFocus = rows,
    ) {
        PlayerTileRows(vm, stringResource(R.string.common_back) to player)
    }
}

/**
 * The tiles under a channel, a row each: OK shows or hides one, ◀ ▶ move it along the player's row. The recently
 * watched channels are shown or hidden by the switch they always had, so the two can never say different things.
 */
@Suppress("FunctionNaming")
@Composable
internal fun PlayerTileRows(vm: SettingsViewModel, backHint: Pair<String, String>) {
    val tiles by vm.playerTiles.collectAsStateWithLifecycle()
    val recents by vm.playerRecents.collectAsStateWithLifecycle()
    val focus = remember { PlayerTile.entries.associateWith { FocusRequester() } }
    // A moved tile's row keeps the cursor once the saved order has caught up with the move.
    var moved by remember { mutableStateOf<Pair<PlayerTile, Int>?>(null) }
    LaunchedEffect(tiles, moved) {
        val (tile, at) = moved ?: return@LaunchedEffect
        if (tiles.all.indexOf(tile) != at) return@LaunchedEffect
        moved = null
        delay(FRAME_MS)
        runCatching { focus.getValue(tile).requestFocus() }
    }
    StageSettingsHeading(stringResource(R.string.settings_player_tiles), tiles.all.size)
    val about = stringResource(R.string.settings_player_tiles_description)
    val ok = stringResource(R.string.common_ok)
    val hints = listOf(
        ok to stringResource(R.string.settings_player_tiles_key_show),
        "◀ ▶" to stringResource(R.string.settings_player_tiles_key_move),
        backHint,
    )
    val resetHints = listOf(ok to stringResource(R.string.settings_key_change), backHint)
    val shown = stringResource(R.string.settings_player_tiles_shown)
    val hidden = stringResource(R.string.settings_player_tiles_hidden)
    tiles.all.forEachIndexed { i, tile ->
        // Keyed by the tile, so its row (and the cursor on it) moves with it rather than staying put.
        key(tile) {
            val title = playerTileLabel(tile)
            val on = if (tile == PlayerTile.RECENTS) recents else tile !in tiles.hidden
            StageSettingRow(
                icon = playerTileIcon(tile),
                title = title,
                desc = "${i + 1} · ${if (on) shown else hidden}",
                value = SettingValue.Switch(on),
                onClick = {
                    if (tile == PlayerTile.RECENTS) vm.setPlayerRecents(!on) else vm.setPlayerTiles(tiles.toggled(tile))
                },
                onStep = { step ->
                    val next = tiles.moved(tile, step)
                    vm.setPlayerTiles(next)
                    // The row follows its tile to the new place.
                    moved = tile to next.all.indexOf(tile)
                },
                modifier = Modifier.focusRequester(focus.getValue(tile)),
                help = SettingHelp(title, about, hints = hints),
            )
        }
    }
    if (!tiles.isDefault || !recents) {
        ResetTilesRow(SettingHelp(stringResource(R.string.settings_player_tiles_reset), about, hints = resetHints)) {
            vm.setPlayerTiles(PlayerTileLayout.DEFAULT)
            vm.setPlayerRecents(true)
        }
    }
}

/** Back to the usual order with every tile shown; there only while something differs from it. */
@Suppress("FunctionNaming")
@Composable
private fun ResetTilesRow(help: SettingHelp, onReset: () -> Unit) = StageSettingRow(
    icon = OwnTVIcon.REFRESH,
    title = stringResource(R.string.settings_player_tiles_reset),
    desc = null,
    value = null,
    onClick = onReset,
    help = help,
)

private const val FRAME_MS = 16L
