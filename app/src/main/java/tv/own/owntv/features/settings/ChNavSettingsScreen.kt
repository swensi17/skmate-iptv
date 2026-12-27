package tv.own.owntv.features.settings

import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.settings.LiveKey
import tv.own.owntv.core.settings.LiveKeyAction
import tv.own.owntv.core.settings.RemoteShortcutAction
import tv.own.owntv.core.settings.RemoteShortcutBinding
import tv.own.owntv.core.settings.RemoteShortcutBindings
import tv.own.owntv.core.settings.RemoteShortcutPress
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.restoreAfterDialogClose
import tv.own.owntv.ui.format.localizedInteger
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

private enum class ChNavDialog { NONE, ENABLED, UP_SKIP, DOWN_SKIP, CAPTURE, ACTION, RESET, LIVE_KEY, LIVE_RESET }

@Composable
fun ChNavSettingsScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val vm: SettingsViewModel = koinViewModel()
    val enabled by vm.chNavEnabled.collectAsStateWithLifecycle()
    val upSkip by vm.chNavUpSkip.collectAsStateWithLifecycle()
    val downSkip by vm.chNavDownSkip.collectAsStateWithLifecycle()
    val bindings by vm.remoteShortcutBindings.collectAsStateWithLifecycle()
    val chosenKeys by vm.liveKeys.collectAsStateWithLifecycle()
    val rewinds by vm.liveLeftRightRewinds.collectAsStateWithLifecycle()
    val liveKeys = remember(chosenKeys, rewinds) { chosenKeys.withRewinds(rewinds) }
    val tiles by vm.playerTiles.collectAsStateWithLifecycle()
    val tileFocus = remember { tv.own.owntv.core.settings.PlayerTile.entries.associateWith { FocusRequester() } }
    // A moved tile's row keeps the cursor once the saved order has caught up with the move.
    var movedTile by remember { mutableStateOf<Pair<tv.own.owntv.core.settings.PlayerTile, Int>?>(null) }
    LaunchedEffect(tiles, movedTile) {
        val (t, at) = movedTile ?: return@LaunchedEffect
        if (tiles.all.indexOf(t) != at) return@LaunchedEffect
        movedTile = null
        kotlinx.coroutines.delay(16)
        runCatching { tileFocus.getValue(t).requestFocus() }
    }
    var pendingLiveKey by remember { mutableStateOf(LiveKey.OK) }
    val liveKeyFocus = remember { LiveKey.entries.associateWith { FocusRequester() } }
    val firstFocus = remember { FocusRequester() }
    val upSkipFocus = remember { FocusRequester() }
    val downSkipFocus = remember { FocusRequester() }
    val bindingFocus = remember { mutableMapOf<Pair<Int, RemoteShortcutPress>, FocusRequester>() }
    var dialog by remember { mutableStateOf(ChNavDialog.NONE) }
    var pendingBinding by remember { mutableStateOf<RemoteShortcutBinding?>(null) }
    var editingExisting by remember { mutableStateOf(false) }
    var dialogReturn by remember { mutableStateOf<FocusRequester?>(null) }

    LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }
    val scrollState = rememberScrollState()
    var savedScroll by remember { mutableIntStateOf(0) }
    LaunchedEffect(dialog) {
        if (dialog != ChNavDialog.NONE) {
            savedScroll = scrollState.value
            return@LaunchedEffect
        }
        if (dialogReturn != null) restoreAfterDialogClose(dialogReturn, scrollState, savedScroll)
        dialogReturn = null
    }

    // The switch, the button assignments as rows, the two skip counts; how it works in the panel.
    val back = stringResource(R.string.common_back)
    val layout = stringResource(R.string.settings_group_layout)
    val pageHints = listOf(stringResource(R.string.common_ok) to stringResource(R.string.settings_key_change), back to layout)
    val about = stringResource(R.string.settings_remote_shortcuts_description)
    StageFullPage(
        parents = listOf(layout),
        title = stringResource(R.string.settings_remote_shortcuts),
        count = "",
        onBack = onBack,
        modifier = modifier,
        scroll = scrollState,
        rowsFocus = firstFocus,
    ) {
        // OK and the arrows on a channel: what most viewers come here for, so first.
        StageSettingsHeading(stringResource(R.string.settings_live_keys), LiveKey.entries.size)
        val liveAbout = stringResource(R.string.settings_live_keys_description)
        val backAbout = stringResource(R.string.settings_live_key_back_desc)
        LiveKey.entries.forEach { key ->
            val title = liveKeyLabel(key)
            val action = liveKeys[key]
            val desc = if (liveKeys.isCustom(key)) {
                liveKeyActionLabel(action)
            } else {
                stringResource(R.string.settings_live_key_default, liveKeyActionLabel(action))
            }
            val focus = liveKeyFocus.getValue(key)
            StageSettingRow(
                icon = liveKeyIcon(key),
                title = title,
                desc = desc,
                value = SettingValue.Opens(null),
                onClick = { dialogReturn = focus; pendingLiveKey = key; dialog = ChNavDialog.LIVE_KEY },
                modifier = Modifier.focusRequester(focus),
                help = SettingHelp(title, if (key == LiveKey.BACK) backAbout else liveAbout, hints = pageHints),
            )
        }
        if (LiveKey.entries.any(liveKeys::isCustom)) {
            val liveResetTitle = stringResource(R.string.settings_live_keys_reset)
            val liveResetDesc = stringResource(R.string.settings_live_keys_reset_description)
            StageSettingRow(
                icon = OwnTVIcon.REFRESH,
                title = liveResetTitle,
                desc = liveResetDesc,
                value = null,
                onClick = { dialog = ChNavDialog.LIVE_RESET },
                help = SettingHelp(liveResetTitle, liveResetDesc, hints = settingHints(null, pinnable = false)),
            )
        }

        val onTitle = stringResource(R.string.settings_remote_shortcuts_enabled)
        val onValue = SettingValue.Switch(enabled)
        val howItWorks = stringResource(R.string.settings_remote_shortcuts_help)
        StageSettingRow(
            icon = OwnTVIcon.CH_NAV,
            title = onTitle,
            desc = stringResource(R.string.settings_line_remote_shortcuts_on),
            value = onValue,
            onClick = { vm.setChNavEnabled(!enabled) },
            help = settingHelp(null, onTitle, stringResource(R.string.settings_remote_shortcuts_enabled_description), onValue, pinnable = false).copy(
                extra = {
                    Text(howItWorks, style = stageText(15, 500), color = StageColors.Muted, modifier = Modifier.padding(top = 14.mpx))
                },
            ),
        )

        val sorted = bindings.sortedWith(compareBy<RemoteShortcutBinding> { it.keyCode }.thenBy { it.press.ordinal })
        // The tiles under a channel: OK shows or hides one, ◀ ▶ move it along the row.
        StageSettingsHeading(stringResource(R.string.settings_player_tiles), tiles.all.size)
        val tilesAbout = stringResource(R.string.settings_player_tiles_description)
        val tileHints = listOf(
            stringResource(R.string.common_ok) to stringResource(R.string.settings_player_tiles_key_show),
            "◀ ▶" to stringResource(R.string.settings_player_tiles_key_move),
            back to layout,
        )
        val shownText = stringResource(R.string.settings_player_tiles_shown)
        val hiddenText = stringResource(R.string.settings_player_tiles_hidden)
        tiles.all.forEachIndexed { i, tile ->
            // Keyed by the tile, so its row (and the cursor on it) moves with it rather than staying put.
            androidx.compose.runtime.key(tile) {
            val title = playerTileLabel(tile)
            val on = tile !in tiles.hidden
            val focus = tileFocus.getValue(tile)
            StageSettingRow(
                icon = playerTileIcon(tile),
                title = title,
                desc = "${i + 1} · ${if (on) shownText else hiddenText}",
                value = SettingValue.Switch(on),
                onClick = { vm.setPlayerTiles(tiles.toggled(tile)) },
                onStep = { step ->
                    val next = tiles.moved(tile, step)
                    vm.setPlayerTiles(next)
                    // The row follows its tile to the new place.
                    movedTile = tile to next.all.indexOf(tile)
                },
                modifier = Modifier.focusRequester(focus),
                help = SettingHelp(title, tilesAbout, hints = tileHints),
            )
            }
        }
        if (!tiles.isDefault) {
            val tilesResetTitle = stringResource(R.string.settings_player_tiles_reset)
            StageSettingRow(
                icon = OwnTVIcon.REFRESH,
                title = tilesResetTitle,
                desc = null,
                value = null,
                onClick = { vm.setPlayerTiles(tv.own.owntv.core.settings.PlayerTileLayout.DEFAULT) },
                help = SettingHelp(tilesResetTitle, tilesAbout, hints = pageHints),
            )
        }
        StageSettingsHeading(stringResource(R.string.settings_remote_shortcuts_assignments), sorted.size)
        val separator = dotSeparator()
        sorted.forEach { binding ->
            val focus = remember(binding.keyCode, binding.press) { bindingFocus.getOrPut(binding.keyCode to binding.press) { FocusRequester() } }
            val pressLabel = stringResource(
                if (binding.press == RemoteShortcutPress.SHORT) R.string.settings_remote_shortcuts_short_press
                else R.string.settings_remote_shortcuts_long_press,
            )
            val title = remoteButtonLabel(binding.keyCode) + separator + pressLabel
            val value = SettingValue.Opens(null)
            StageSettingRow(
                icon = remoteButtonIcon(binding.keyCode, binding.action),
                title = title,
                desc = remoteActionLabel(binding.action),
                value = value,
                onClick = {
                    dialogReturn = focus
                    pendingBinding = binding
                    editingExisting = true
                    dialog = ChNavDialog.ACTION
                },
                modifier = Modifier.focusRequester(focus),
                help = SettingHelp(title, about, hints = pageHints),
            )
        }
        val addTitle = stringResource(R.string.settings_remote_shortcuts_add)
        val addDesc = stringResource(R.string.settings_remote_shortcuts_add_description)
        StageSettingRow(
            icon = OwnTVIcon.ADD,
            title = addTitle,
            desc = addDesc,
            value = SettingValue.Opens(null),
            onClick = { editingExisting = false; dialog = ChNavDialog.CAPTURE },
            help = SettingHelp(addTitle, addDesc, hints = settingHints(SettingValue.Opens(null), pinnable = false)),
        )
        val resetTitle = stringResource(R.string.settings_remote_shortcuts_reset)
        val resetDesc = stringResource(R.string.settings_remote_shortcuts_reset_description)
        StageSettingRow(
            icon = OwnTVIcon.REFRESH,
            title = resetTitle,
            desc = resetDesc,
            value = null,
            onClick = { dialog = ChNavDialog.RESET },
            help = SettingHelp(resetTitle, resetDesc, hints = settingHints(null, pinnable = false)),
        )

        StageSettingsHeading(stringResource(R.string.settings_skip_counts), 2)
        val upTitle = stringResource(R.string.settings_ch_nav_up)
        val upDesc = stringResource(R.string.settings_ch_nav_up_description)
        val upValue = SettingValue.Opens(pageSkipText(upSkip))
        StageSettingRow(
            icon = OwnTVIcon.PAGE_TOWARD_FIRST,
            title = upTitle,
            desc = upDesc,
            value = upValue,
            onClick = { dialogReturn = upSkipFocus; dialog = ChNavDialog.UP_SKIP },
            modifier = Modifier.focusRequester(upSkipFocus),
            help = settingHelp(null, upTitle, upDesc, upValue, pinnable = false),
        )
        val downTitle = stringResource(R.string.settings_ch_nav_down)
        val downDesc = stringResource(R.string.settings_ch_nav_down_description)
        val downValue = SettingValue.Opens(pageSkipText(downSkip))
        StageSettingRow(
            icon = OwnTVIcon.PAGE_TOWARD_LAST,
            title = downTitle,
            desc = downDesc,
            value = downValue,
            onClick = { dialogReturn = downSkipFocus; dialog = ChNavDialog.DOWN_SKIP },
            modifier = Modifier.focusRequester(downSkipFocus),
            help = settingHelp(null, downTitle, downDesc, downValue, pinnable = false),
        )
    }

    when (dialog) {
        ChNavDialog.ENABLED -> PickerDialog(
            title = stringResource(R.string.settings_remote_shortcuts_enabled),
            options = listOf("true" to stringResource(R.string.common_on), "false" to stringResource(R.string.common_off)),
            selected = enabled.toString(),
            onSelect = { value -> vm.setChNavEnabled(value.toBoolean()); dialog = ChNavDialog.NONE },
            onDismiss = { dialog = ChNavDialog.NONE },
        )
        ChNavDialog.UP_SKIP -> pageSkipDialog(
            title = stringResource(R.string.settings_ch_nav_up),
            skip = upSkip,
            onSet = vm::setChNavUpSkip,
            onDismiss = { dialog = ChNavDialog.NONE },
        )
        ChNavDialog.DOWN_SKIP -> pageSkipDialog(
            title = stringResource(R.string.settings_ch_nav_down),
            skip = downSkip,
            onSet = vm::setChNavDownSkip,
            onDismiss = { dialog = ChNavDialog.NONE },
        )
        ChNavDialog.CAPTURE -> RemoteButtonCapturePopup(
            onCaptured = { keyCode, press ->
                pendingBinding = RemoteShortcutBinding(keyCode, press, RemoteShortcutAction.OPEN_HOME)
                dialog = ChNavDialog.ACTION
            },
            onDismiss = { dialog = ChNavDialog.NONE },
        )
        ChNavDialog.ACTION -> pendingBinding?.let { binding ->
            val actionOptions = RemoteShortcutAction.entries.map { it.name to remoteActionLabel(it) }
            PickerDialog(
                title = stringResource(R.string.settings_remote_shortcuts_choose_action),
                options = if (editingExisting) listOf(String() to stringResource(R.string.common_delete)) + actionOptions else actionOptions,
                selected = binding.action.name,
                searchable = true,
                leadingIcons = buildMap {
                    if (editingExisting) put(String(), OwnTVIcon.CLOSE)
                    RemoteShortcutAction.entries.forEach { put(it.name, remoteActionIcon(it)) }
                },
                onSelect = { value ->
                    if (value.isEmpty()) vm.removeRemoteShortcutBinding(binding.keyCode, binding.press)
                    else vm.setRemoteShortcutBinding(binding.copy(action = RemoteShortcutAction.valueOf(value)))
                    pendingBinding = null
                    dialog = ChNavDialog.NONE
                },
                onDismiss = { pendingBinding = null; dialog = ChNavDialog.NONE },
            )
        }
        ChNavDialog.RESET -> PickerDialog(
            title = stringResource(R.string.settings_remote_shortcuts_reset),
            options = listOf(
                "true" to stringResource(R.string.common_reset),
                "false" to stringResource(R.string.common_cancel),
            ),
            selected = "false",
            onSelect = { value ->
                if (value.toBoolean()) vm.resetRemoteShortcutBindings()
                dialog = ChNavDialog.NONE
            },
            onDismiss = { dialog = ChNavDialog.NONE },
        )
        ChNavDialog.LIVE_KEY -> {
            val key = pendingLiveKey
            val options = liveKeyChoices(key).map { it.name to liveKeyActionLabel(it) }
            PickerDialog(
                title = stringResource(R.string.settings_live_keys_choose, liveKeyLabel(key)),
                options = options,
                selected = liveKeys[key].name,
                searchable = true,
                leadingIcons = liveKeyChoices(key).associate { it.name to liveKeyActionIcon(it) },
                onSelect = { value ->
                    vm.setLiveKey(key, LiveKeyAction.valueOf(value))
                    dialog = ChNavDialog.NONE
                },
                onDismiss = { dialog = ChNavDialog.NONE },
            )
        }
        ChNavDialog.LIVE_RESET -> PickerDialog(
            title = stringResource(R.string.settings_live_keys_reset),
            options = listOf(
                "true" to stringResource(R.string.common_reset),
                "false" to stringResource(R.string.common_cancel),
            ),
            selected = "false",
            onSelect = { value ->
                if (value.toBoolean()) vm.resetLiveKeys()
                dialog = ChNavDialog.NONE
            },
            onDismiss = { dialog = ChNavDialog.NONE },
        )
        ChNavDialog.NONE -> Unit
    }
}

@Composable
private fun RemoteButtonCapturePopup(
    onCaptured: (Int, RemoteShortcutPress) -> Unit,
    onDismiss: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    var activeKey by remember { mutableIntStateOf(AndroidKeyEvent.KEYCODE_UNKNOWN) }
    var pressedAt by remember { mutableStateOf(0L) }
    BackHandler { onDismiss() }

    // A Stage popup that takes the next key press; the panel catches it before the focused button does.
    LaunchedEffect(focus) {
        withFrameNanos { }
        kotlinx.coroutines.delay(60)
        runCatching { focus.requestFocus() }
    }
    val captureKeyEvent: (androidx.compose.ui.input.key.KeyEvent) -> Boolean = { event ->
        val keyCode = event.nativeKeyEvent.keyCode
        if (RemoteShortcutBindings.isProtectedKey(keyCode)) {
            false
        } else {
            when (event.type) {
                KeyEventType.KeyDown -> {
                    if (activeKey == AndroidKeyEvent.KEYCODE_UNKNOWN) {
                        activeKey = keyCode
                        pressedAt = System.currentTimeMillis()
                    }
                    activeKey == keyCode
                }
                KeyEventType.KeyUp -> {
                    if (activeKey != keyCode) false
                    else {
                        val press = if (System.currentTimeMillis() - pressedAt >= CAPTURE_LONG_PRESS_MS) {
                            RemoteShortcutPress.LONG
                        } else RemoteShortcutPress.SHORT
                        activeKey = AndroidKeyEvent.KEYCODE_UNKNOWN
                        onCaptured(keyCode, press)
                        true
                    }
                }
                else -> activeKey == keyCode
            }
        }
    }
    tv.own.owntv.ui.stage.StagePopup(
        onDismiss = onDismiss,
        title = stringResource(R.string.settings_remote_shortcuts_capture_title),
        body = stringResource(R.string.settings_remote_shortcuts_capture_description),
        width = 760.mpx,
        modifier = Modifier.onPreviewKeyEvent(captureKeyEvent),
        buttons = {
            tv.own.owntv.ui.stage.StageButton(stringResource(R.string.common_cancel), onClick = onDismiss, height = 56.mpx, textSize = 19, modifier = Modifier.focusRequester(focus))
        },
    )
}

@Composable
private fun remoteButtonLabel(keyCode: Int): String = when {
    keyCode in AndroidKeyEvent.KEYCODE_0..AndroidKeyEvent.KEYCODE_9 ->
        localizedInteger(keyCode - AndroidKeyEvent.KEYCODE_0, grouping = false)
    keyCode in AndroidKeyEvent.KEYCODE_NUMPAD_0..AndroidKeyEvent.KEYCODE_NUMPAD_9 ->
        localizedInteger(keyCode - AndroidKeyEvent.KEYCODE_NUMPAD_0, grouping = false)
    else -> when (keyCode) {
    AndroidKeyEvent.KEYCODE_CHANNEL_UP -> stringResource(R.string.settings_remote_button_channel_up)
    AndroidKeyEvent.KEYCODE_CHANNEL_DOWN -> stringResource(R.string.settings_remote_button_channel_down)
    AndroidKeyEvent.KEYCODE_MEDIA_REWIND -> stringResource(R.string.settings_remote_button_rewind)
    AndroidKeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> stringResource(R.string.settings_remote_button_fast_forward)
    AndroidKeyEvent.KEYCODE_MEDIA_PREVIOUS -> stringResource(R.string.settings_remote_button_previous)
    AndroidKeyEvent.KEYCODE_MEDIA_NEXT -> stringResource(R.string.settings_remote_button_next)
    AndroidKeyEvent.KEYCODE_LAST_CHANNEL -> stringResource(R.string.settings_remote_button_last_channel)
    AndroidKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
    AndroidKeyEvent.KEYCODE_MEDIA_PLAY,
    AndroidKeyEvent.KEYCODE_MEDIA_PAUSE,
    -> stringResource(R.string.settings_remote_action_play_pause)
    AndroidKeyEvent.KEYCODE_GUIDE -> stringResource(R.string.common_nav_guide)
    AndroidKeyEvent.KEYCODE_INFO -> stringResource(R.string.player_tool_info)
    AndroidKeyEvent.KEYCODE_MENU -> stringResource(R.string.settings_remote_button_menu)
    AndroidKeyEvent.KEYCODE_CAPTIONS -> stringResource(R.string.player_tool_subtitles)
    AndroidKeyEvent.KEYCODE_PROG_RED -> stringResource(R.string.settings_remote_button_red)
    AndroidKeyEvent.KEYCODE_PROG_GREEN -> stringResource(R.string.settings_remote_button_green)
    AndroidKeyEvent.KEYCODE_PROG_YELLOW -> stringResource(R.string.settings_remote_button_yellow)
    AndroidKeyEvent.KEYCODE_PROG_BLUE -> stringResource(R.string.settings_remote_button_blue)
        else -> stringResource(R.string.settings_remote_shortcuts_unknown_button, keyCode)
    }
}

private fun remoteButtonIcon(keyCode: Int, fallbackAction: RemoteShortcutAction): OwnTVIcon = when {
    keyCode in AndroidKeyEvent.KEYCODE_0..AndroidKeyEvent.KEYCODE_9 ||
        keyCode in AndroidKeyEvent.KEYCODE_NUMPAD_0..AndroidKeyEvent.KEYCODE_NUMPAD_9 -> OwnTVIcon.MORE
    else -> when (keyCode) {
        AndroidKeyEvent.KEYCODE_CHANNEL_UP -> OwnTVIcon.REMOTE_CHANNEL_UP
        AndroidKeyEvent.KEYCODE_CHANNEL_DOWN -> OwnTVIcon.REMOTE_CHANNEL_DOWN
        AndroidKeyEvent.KEYCODE_MEDIA_REWIND -> OwnTVIcon.REWIND
        AndroidKeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> OwnTVIcon.FORWARD
        AndroidKeyEvent.KEYCODE_MEDIA_PREVIOUS -> OwnTVIcon.SKIP_PREVIOUS
        AndroidKeyEvent.KEYCODE_MEDIA_NEXT -> OwnTVIcon.SKIP_NEXT
        AndroidKeyEvent.KEYCODE_LAST_CHANNEL -> OwnTVIcon.HISTORY
        AndroidKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
        AndroidKeyEvent.KEYCODE_MEDIA_PLAY,
        -> OwnTVIcon.PLAY
        AndroidKeyEvent.KEYCODE_MEDIA_PAUSE -> OwnTVIcon.PAUSE
        AndroidKeyEvent.KEYCODE_GUIDE -> OwnTVIcon.EPG
        AndroidKeyEvent.KEYCODE_INFO -> OwnTVIcon.INFO
        AndroidKeyEvent.KEYCODE_MENU -> OwnTVIcon.MENU
        AndroidKeyEvent.KEYCODE_CAPTIONS -> OwnTVIcon.SUBTITLE
        AndroidKeyEvent.KEYCODE_PROG_RED,
        AndroidKeyEvent.KEYCODE_PROG_GREEN,
        AndroidKeyEvent.KEYCODE_PROG_YELLOW,
        AndroidKeyEvent.KEYCODE_PROG_BLUE,
        -> OwnTVIcon.LIVE_DOT
        else -> remoteActionIcon(fallbackAction)
    }
}

private const val CAPTURE_LONG_PRESS_MS = 600L
