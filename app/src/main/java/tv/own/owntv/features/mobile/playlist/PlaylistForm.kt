@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.playlist

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.core.settings.PlaylistAutoRefresh
import tv.own.owntv.core.settings.PlaylistRefresh
import tv.own.owntv.features.mobile.kit.MobileButton
import tv.own.owntv.features.mobile.kit.MobileChoiceSheet
import tv.own.owntv.features.mobile.kit.MobileField
import tv.own.owntv.features.mobile.kit.MobileHaptics
import tv.own.owntv.features.mobile.kit.MobileRow
import tv.own.owntv.features.mobile.kit.MobileScroll
import tv.own.owntv.features.mobile.kit.MobileSwitch
import tv.own.owntv.features.setup.playlistAutoRefreshLabel

/** The fields of one kind of playlist. The rarely needed ones stand under "More". */
@Composable
internal fun PlaylistForm(
    draft: PlaylistDraft,
    editing: Boolean,
    onChange: (PlaylistDraft) -> Unit,
    guide: @Composable () -> Unit = {},
    onSubmit: () -> Unit,
) {
    var more by remember { mutableStateOf(editing) }
    MobileScroll(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            if (editing || !draft.saved) AddressFields(draft, editing, onChange)
            MobileField(stringResource(R.string.setup_source_name_optional), draft.name, { onChange(draft.copy(name = it)) }, last = !more)
            if (more) {
                if (draft.type != SourceType.STALKER) {
                    MobileField(
                        stringResource(R.string.settings_epg_sources_url), draft.guide, { onChange(draft.copy(guide = it.trim())) },
                        example = stringResource(R.string.settings_epg_sources_url_hint), keyboard = KeyboardType.Uri,
                    )
                }
                MobileField(stringResource(R.string.setup_user_agent_optional), draft.userAgent, { onChange(draft.copy(userAgent = it)) }, last = true)
            }
        }
        guide()
        if (more) MoreRows(draft, onChange) else MobileRow(stringResource(R.string.common_nav_more), { more = true })
        MobileButton(
            stringResource(if (editing) R.string.common_save else R.string.setup_start_import), onSubmit,
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp), enabled = draft.complete(editing),
        )
    }
}

@Composable
private fun AddressFields(draft: PlaylistDraft, editing: Boolean, onChange: (PlaylistDraft) -> Unit) {
    val address = { typed: String -> onChange(draft.copy(address = typed.trim())) }
    val foreign = if (draft.foreign && !editing) stringResource(R.string.setup_error_foreign_link) else null
    when (draft.type) {
        SourceType.XTREAM -> {
            MobileField(
                stringResource(R.string.setup_server_url), draft.address, address, example = stringResource(R.string.setup_server_example),
                keyboard = KeyboardType.Uri, problem = foreign,
            )
            MobileField(stringResource(R.string.setup_username), draft.login, { onChange(draft.copy(login = it.trim())) }, keyboard = KeyboardType.Ascii)
            PasswordField(draft, editing, onChange)
        }
        SourceType.STALKER -> {
            MobileField(
                stringResource(R.string.setup_portal_url), draft.address, address, example = stringResource(R.string.setup_portal_example),
                keyboard = KeyboardType.Uri,
            )
            MobileField(
                stringResource(R.string.setup_mac_address), draft.mac, { onChange(draft.copy(mac = it.uppercase())) }, example = "00:1A:79:AA:BB:CC",
                keyboard = KeyboardType.Ascii, problem = if (draft.macWrong) stringResource(R.string.setup_mac_invalid) else null,
            )
        }
        else -> MobileField(
            stringResource(R.string.mobile_playlist_link), draft.address, address, example = "https://", keyboard = KeyboardType.Uri,
            problem = foreign,
        )
    }
}

@Composable
private fun PasswordField(draft: PlaylistDraft, editing: Boolean, onChange: (PlaylistDraft) -> Unit) = MobileField(
    stringResource(if (editing) R.string.setup_password_keep else R.string.setup_password), draft.password,
    { onChange(draft.copy(password = it.trim())) }, password = true,
)

@Composable
private fun MoreRows(draft: PlaylistDraft, onChange: (PlaylistDraft) -> Unit) {
    var choosing by remember { mutableStateOf(false) }
    if (draft.type != SourceType.M3U && draft.type != SourceType.LOCAL_BACKUP) {
        MobileRow(stringResource(R.string.setup_movies), { onChange(draft.copy(movies = !draft.movies)) }, touch = if (draft.movies) MobileHaptics.OFF else MobileHaptics.ON) { MobileSwitch(draft.movies) }
        MobileRow(stringResource(R.string.setup_series), { onChange(draft.copy(series = !draft.series)) }, touch = if (draft.series) MobileHaptics.OFF else MobileHaptics.ON) { MobileSwitch(draft.series) }
    }
    MobileRow(stringResource(R.string.setup_auto_refresh), { choosing = true }, line = playlistAutoRefreshLabel(draft.refresh))
    if (choosing) {
        // The interval in days keeps the one already set; its own picker stays a TV setting.
        val modes = PlaylistAutoRefresh.entries.filter { it != PlaylistAutoRefresh.MANUAL }.map { PlaylistRefresh(it) } +
            PlaylistRefresh(PlaylistAutoRefresh.MANUAL, 1) + PlaylistRefresh(PlaylistAutoRefresh.MANUAL)
        MobileChoiceSheet(
            stringResource(R.string.setup_auto_refresh), modes.map { it to playlistAutoRefreshLabel(it) }, draft.refresh,
            { onChange(draft.copy(refresh = it)) }, { choosing = false },
        )
    }
}
