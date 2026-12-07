package tv.own.owntv.features.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.mcp.McpController
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVSpinner
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/** This screen's rows as Settings search finds them. */
internal val MCP_SEARCH_ROWS: List<Int> = listOf(
    R.string.settings_mcp_toggle,
    R.string.settings_mcp_full,
    R.string.settings_mcp_renew,
    R.string.settings_mcp_layout_reset,
    R.string.settings_mcp_revert,
    R.string.settings_mcp_logos_reset,
)

/**
 * MCP (BETA): lets an AI assistant (ChatGPT, Claude, Gemini, Grok) change the look of the app,
 * and with "Full access" (off by default) manage playlists, channels and settings. Off until the user turns
 * it on; then the page shows a QR code that opens the instructions on a phone, with the address kept after `#` so it
 * never reaches a server. Without full access only the look can be changed (see McpTools).
 */
@Composable
fun McpScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val mcp: McpController = koinInject()
    val state by mcp.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var canRevert by remember { mutableStateOf(mcp.canRevert()) }
    var reverted by remember { mutableStateOf(false) }
    var full by remember { mutableStateOf(mcp.fullAccess) }
    var layoutChanged by remember { mutableStateOf(mcp.layoutChanged()) }
    val rowsFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { rowsFocus.requestFocus() } }
    LaunchedEffect(state) {
        canRevert = mcp.canRevert()
        full = mcp.fullAccess
        layoutChanged = mcp.layoutChanged()
    }

    val explanation = stringResource(R.string.settings_mcp_explanation)
    StageFullPage(
        parents = listOf(stringResource(R.string.settings_group_app)),
        title = stringResource(R.string.settings_mcp_title),
        count = pluralStringResource(R.plurals.settings_setting_count, 1, 1),
        onBack = onBack,
        modifier = modifier,
        rowsFocus = rowsFocus,
    ) {
        val on = state !is McpController.State.Off
        McpCard(state)
        val toggle = stringResource(R.string.settings_mcp_toggle)
        StageSettingRow(
            icon = OwnTVIcon.NETWORK,
            title = toggle,
            desc = stringResource(R.string.settings_mcp_toggle_desc),
            value = SettingValue.Switch(on),
            onClick = { if (on) mcp.stop() else mcp.start() },
            help = SettingHelp(toggle, explanation, hints = settingHints(SettingValue.Switch(on), pinnable = false)),
        )
        if (on) {
            val fullTitle = stringResource(R.string.settings_mcp_full)
            StageSettingRow(
                icon = OwnTVIcon.CODE,
                title = fullTitle,
                desc = stringResource(if (full) R.string.settings_mcp_full_on else R.string.settings_mcp_full_desc),
                value = SettingValue.Switch(full),
                onClick = {
                    full = !full
                    mcp.fullAccess = full
                },
                help = SettingHelp(
                    fullTitle,
                    explanation,
                    hints = settingHints(SettingValue.Switch(full), pinnable = false),
                ),
            )
            val renew = stringResource(R.string.settings_mcp_renew)
            StageSettingRow(
                icon = OwnTVIcon.REFRESH,
                title = renew,
                desc = stringResource(R.string.settings_mcp_renew_desc),
                value = null,
                onClick = { mcp.renew() },
                help = SettingHelp(renew, explanation, hints = settingHints(null, pinnable = false)),
            )
        }
        if (layoutChanged) {
            val reset = stringResource(R.string.settings_mcp_layout_reset)
            StageSettingRow(
                icon = OwnTVIcon.GRID,
                title = reset,
                desc = stringResource(R.string.settings_mcp_layout_reset_desc),
                value = null,
                onClick = {
                    mcp.resetLayout()
                    layoutChanged = false
                    canRevert = mcp.canRevert()
                },
                help = SettingHelp(reset, explanation, hints = settingHints(null, pinnable = false)),
            )
        }
        if (canRevert || reverted) {
            val revert = stringResource(R.string.settings_mcp_revert)
            StageSettingRow(
                icon = OwnTVIcon.HISTORY,
                title = revert,
                desc = stringResource(
                    if (reverted) R.string.settings_mcp_reverted else R.string.settings_mcp_revert_desc,
                ),
                value = null,
                onClick = {
                    scope.launch {
                        reverted = mcp.revert()
                        canRevert = mcp.canRevert()
                    }
                },
                help = SettingHelp(revert, explanation, hints = settingHints(null, pinnable = false)),
            )
        }
        mcpLogosReset(explanation)
        McpHowTo()
    }
}

/** The assistant's channel logos stay after it is switched off: this puts the playlist's back. */
@Composable
private fun mcpLogosReset(explanation: String) {
    val settings: SettingsRepository = koinInject()
    val store: CustomizationStore = koinInject()
    val profileId by settings.activeProfileId.collectAsStateWithLifecycle(null)
    val id = profileId ?: return
    val live by remember(id) { store.observe(id, MediaType.LIVE) }.collectAsStateWithLifecycle(null)
    if (live?.itemLogos.isNullOrEmpty()) return
    val scope = rememberCoroutineScope()
    val title = stringResource(R.string.settings_mcp_logos_reset)
    StageSettingRow(
        icon = OwnTVIcon.REFRESH,
        title = title,
        desc = stringResource(R.string.settings_mcp_logos_reset_desc),
        value = null,
        onClick = { scope.launch { store.clearItemLogos(id, MediaType.LIVE) } },
        help = SettingHelp(title, explanation, hints = settingHints(null, pinnable = false)),
    )
}

/** What this is, how to connect and why it is safe: plain reading under the rows, so the QR card stays short. */
@Composable
private fun McpHowTo() {
    Column(Modifier.fillMaxWidth().padding(top = 8.mpx, start = 14.mpx, end = 14.mpx, bottom = 8.mpx)) {
        McpHowBlock(R.string.settings_mcp_how_what_title, R.string.settings_mcp_how_what)
        McpHowBlock(R.string.settings_mcp_how_steps_title, R.string.settings_mcp_how_steps)
        McpHowBlock(R.string.settings_mcp_how_safe_title, R.string.settings_mcp_how_safe)
    }
}

/** A block of the description. It takes focus so the arrow keys scroll it into view on a small screen. */
@Composable
private fun McpHowBlock(title: Int, body: Int) {
    var focused by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().padding(top = 8.mpx)
            .clip(RoundedCornerShape(HOW_CORNER.mpx))
            .background(if (focused) StageColors.Text.copy(alpha = HOW_FOCUS_ALPHA) else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .padding(horizontal = HOW_PAD.mpx, vertical = HOW_PAD.mpx),
    ) {
        Text(stringResource(title), style = stageText(HINT_SIZE, BOLD), color = StageColors.Text)
        Text(
            stringResource(body),
            style = stageText(HINT_SIZE, MEDIUM),
            color = StageColors.Muted,
            modifier = Modifier.padding(top = 4.mpx),
        )
    }
}

/** The middle of the page: what the state is, and the QR code with the address once it is ready. */
@Composable
private fun McpCard(state: McpController.State) {
    Column(
        Modifier.fillMaxWidth().padding(top = 8.mpx, bottom = 12.mpx),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when (state) {
            is McpController.State.Ready -> {
                val qr = remember(state.url) {
                    tv.own.owntv.core.companion.CompanionLink.renderQr("$PAGE#u=${android.net.Uri.encode(state.url)}")
                }
                if (qr != null) {
                    Box(
                        Modifier.size(QR_DP.mpx).clip(RoundedCornerShape(QR_CORNER.mpx)).background(Color.White)
                            .padding(QR_PAD.mpx),
                    ) {
                        Image(qr.asImageBitmap(), contentDescription = null, modifier = Modifier.size(QR_DP.mpx))
                    }
                }
                Text(
                    stringResource(
                        if (state.connected) R.string.settings_mcp_connected else R.string.settings_mcp_ready,
                    ),
                    style = stageText(LINE_SIZE, BOLD),
                    color = StageColors.Text,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = GAP.mpx, start = SIDE.mpx, end = SIDE.mpx),
                )
            }
            is McpController.State.Starting -> {
                OwnTVSpinner(sizeDp = SPINNER_DP, color = StageColors.Text)
                Text(
                    stringResource(R.string.settings_mcp_starting),
                    style = stageText(LINE_SIZE, BOLD),
                    color = StageColors.Text,
                )
            }
            is McpController.State.Offline -> Text(
                stringResource(R.string.settings_mcp_offline),
                style = stageText(LINE_SIZE, BOLD),
                color = StageColors.Text,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = SIDE.mpx),
            )
            is McpController.State.Off -> Text(
                stringResource(R.string.settings_mcp_off),
                style = stageText(HINT_SIZE, MEDIUM),
                color = StageColors.Muted,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = SIDE.mpx),
            )
        }
    }
}

private const val PAGE = "https://skmate.uz/mcp/"
private const val QR_DP = 200
private const val HOW_CORNER = 12
private const val HOW_PAD = 10
private const val HOW_FOCUS_ALPHA = 0.12f
private const val QR_CORNER = 20
private const val QR_PAD = 16
private const val GAP = 14
private const val SIDE = 24
private const val BOLD = 800
private const val MEDIUM = 500
private const val SPINNER_DP = 48
private const val LINE_SIZE = 24
private const val HINT_SIZE = 18
