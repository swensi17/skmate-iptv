@file:Suppress("FunctionNaming", "LongMethod", "MaxLineLength")

package tv.own.owntv.features.mobile.playlist

import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.companion.PlaylistInput
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.kino.KinoPlaces
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.core.settings.PlaylistRefresh
import tv.own.owntv.features.kino.placeTitle
import tv.own.owntv.features.mobile.MobileNav
import tv.own.owntv.features.mobile.MobileRoute
import tv.own.owntv.features.mobile.kit.FormWidth
import tv.own.owntv.features.mobile.kit.MobileCheckRow
import tv.own.owntv.features.mobile.kit.MobileConfirm
import tv.own.owntv.features.mobile.kit.MobileFullPage
import tv.own.owntv.features.mobile.kit.MobileGroup
import tv.own.owntv.features.mobile.kit.MobileIconButton
import tv.own.owntv.features.mobile.kit.MobileList
import tv.own.owntv.features.mobile.kit.MobileListSheet
import tv.own.owntv.features.mobile.kit.MobileRow
import tv.own.owntv.features.mobile.kit.RowsWidth
import tv.own.owntv.features.mobile.kit.mobileAccent
import tv.own.owntv.features.mobile.settings.GuideRow
import tv.own.owntv.features.mobile.settings.SwitchRow
import tv.own.owntv.features.settings.EpgSourcesViewModel
import tv.own.owntv.features.settings.EpgSyncUi
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.features.settings.mayBeSecure
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVSpinner
import tv.own.owntv.ui.theme.StageColors

@Composable
internal fun MobilePlaylists(vm: SettingsViewModel, nav: MobileNav) {
    val sources by vm.loadedSources.collectAsStateWithLifecycle()
    val expiry by vm.sourceExpiry.collectAsStateWithLifecycle()
    val hidden by vm.hiddenSourceIds.collectAsStateWithLifecycle()
    val defaultId by vm.defaultSourceId.collectAsStateWithLifecycle()
    val libraries by vm.librarySourceIds.collectAsStateWithLifecycle()
    val kinoOff by vm.kinoOff.collectAsStateWithLifecycle()
    val deleting by vm.deletingSourceIds.collectAsStateWithLifecycle()
    val troubles = refreshTroubles()
    var menuFor by remember { mutableStateOf<SourceEntity?>(null) }
    var removing by remember { mutableStateOf<SourceEntity?>(null) }
    val add = { nav.open(MobileRoute.AddPlaylist) }
    MobileFullPage(
        stringResource(R.string.settings_playlists), nav::back,
        actions = { MobileIconButton(OwnTVIcon.ADD, stringResource(R.string.setup_add_playlist), add) },
        widest = RowsWidth,
    ) {
        val list = sources ?: return@MobileFullPage
        val row: @Composable (SourceEntity) -> Unit = { source ->
            val sync by remember(source.id) { vm.syncState(source.id) }.collectAsStateWithLifecycle(null)
            val busy = source.id in deleting || sync?.isActive == true
            MobileRow(
                source.name, { menuFor = source }, icon = OwnTVIcon.PLAYLIST,
                titleColor = if (source.id in hidden) StageColors.Dim else StageColors.Text,
                line = troubles[source.id] ?: listOfNotNull(
                    source.kindName(), expiry[source.id]?.let { stringResource(R.string.settings_sources_expiry, it) },
                    if (source.id == defaultId) stringResource(R.string.setup_default_playlist) else null,
                ).joinToString(" \u00b7 "),
            ) {
                if (busy) OwnTVSpinner(sizeDp = 22, color = mobileAccent) else OwnTVIcon(OwnTVIcon.MORE, StageColors.Muted)
            }
        }
        MobileList {
            items(list.filter { it.id !in libraries }, key = { it.id }) { row(it) }
            if (list.all { it.id in libraries }) {
                item(key = "add") {
                    MobileRow(stringResource(R.string.setup_add_playlist), add, icon = OwnTVIcon.ADD, line = stringResource(R.string.settings_sources_empty))
                }
            }
            item(key = "libraries") { MobileGroup(stringResource(R.string.kino_libraries)) }
            items(KinoPlaces, key = { it }) { place ->
                val isOn = place !in kinoOff
                SwitchRow(OwnTVIcon.KINO, stringResource(placeTitle(place)), isOn) { vm.setKinoOff(place, isOn) }
            }
            items(list.filter { it.id in libraries }, key = { it.id }) { row(it) }
            item(key = "add-library") {
                MobileRow(
                    stringResource(R.string.kino_add), { nav.open(MobileRoute.AddLibrary) }, icon = OwnTVIcon.ADD,
                    line = stringResource(R.string.kino_add_hint),
                )
            }
        }
    }
    menuFor?.let { source ->
        PlaylistMenu(source, vm, nav, isLibrary = source.id in libraries, hidden = source.id in hidden, isDefault = source.id == defaultId, onDelete = { removing = source }) { menuFor = null }
    }
    removing?.let { source ->
        MobileConfirm(
            stringResource(R.string.settings_sources_delete_title, source.name), stringResource(R.string.settings_sources_delete_message),
            stringResource(R.string.common_delete), onConfirm = { vm.delete(source) }, onDismiss = { removing = null },
        )
    }
}

@Composable
private fun SourceEntity.kindName(): String = stringResource(
    when (type) {
        SourceType.XTREAM -> R.string.setup_xtream
        SourceType.STALKER -> R.string.setup_stalker_mac
        else -> R.string.setup_m3u
    },
)

@Suppress("LongParameterList")
@Composable
private fun PlaylistMenu(
    source: SourceEntity,
    vm: SettingsViewModel,
    nav: MobileNav,
    isLibrary: Boolean,
    hidden: Boolean,
    isDefault: Boolean,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) = MobileListSheet(source.name, onDismiss) { close ->
    item { MobileRow(stringResource(R.string.settings_refresh_now), { close { vm.resync(source) } }, icon = OwnTVIcon.REFRESH) }
    item { MobileRow(stringResource(R.string.common_edit), { close { nav.open(MobileRoute.EditPlaylist(source)) } }, icon = OwnTVIcon.PENCIL) }
    if (!isLibrary) item {
        val groups = MobileRoute.Groups(MediaType.LIVE, source.id, source.name)
        MobileRow(stringResource(R.string.content_live_groups), { close { nav.open(groups) } }, icon = OwnTVIcon.LIST)
    }
    item {
        MobileRow(
            stringResource(if (hidden) R.string.common_show else R.string.common_hide), { close { vm.setSourceHidden(source.id, !hidden) } },
            icon = OwnTVIcon.EYE_OFF,
        )
    }
    if (!isLibrary) item {
        MobileCheckRow(
            stringResource(R.string.setup_default_playlist), isDefault,
        ) { close { vm.setDefaultSource(if (isDefault) NO_DEFAULT else source.id) } }
    }
    if (source.mayBeSecure) item {
        val trusted by vm.trustedSourceIds.collectAsStateWithLifecycle()
        val isTrusted = source.id in trusted
        MobileCheckRow(stringResource(R.string.settings_sources_trust), isTrusted) { close { vm.setSourceTrusted(source, !isTrusted) } }
    }
    item {
        MobileRow(stringResource(R.string.common_delete), { close(onDelete) }, icon = OwnTVIcon.TRASH, titleColor = StageColors.Danger)
    }
}

private const val NO_DEFAULT = -1L

@Composable
internal fun MobileEditPlaylist(source: SourceEntity, vm: SettingsViewModel, onBack: () -> Unit) {
    val refresh by vm.playlistAutoRefresh.collectAsStateWithLifecycle()
    val defaultId by vm.defaultSourceId.collectAsStateWithLifecycle()
    var draft by remember(source.id) { mutableStateOf(source.asDraft(refresh[source.id] ?: PlaylistRefresh.OFF)) }
    MobileFullPage(source.name, onBack, widest = FormWidth) {
        PlaylistForm(draft, editing = true, onChange = { draft = it }, guide = { PlaylistGuideRow(source.id) }) {
            vm.save(source, draft, isDefault = source.id == defaultId)
            onBack()
        }
    }
}

/** The switch of the guide the playlist brings itself, the same as in the settings; like there, it works at once. */
@Composable
private fun PlaylistGuideRow(playlistId: Long) {
    val vm: EpgSourcesViewModel = koinViewModel()
    val guides by vm.playlistGuides.collectAsStateWithLifecycle()
    val deleting by vm.deletingIds.collectAsStateWithLifecycle()
    val guide = guides.firstOrNull { it.playlist.id == playlistId } ?: return
    GuideRow(stringResource(R.string.mobile_guide_playlist), guide.urls.first(), guide.listed, deleting, vm) { vm.setPlaylistGuide(guide.playlist, it) }
}

/** What the form does not show (a portal's own numbers, the referer) goes back as it was. */
private fun SettingsViewModel.save(source: SourceEntity, draft: PlaylistDraft, isDefault: Boolean) = updateSource(
    source.id, draft.name, PlaylistInput.typed(draft.address), draft.login, draft.password.ifEmpty { source.password.orEmpty() },
    draft.userAgent, draft.guide, draft.refresh, isDefault, mac = draft.mac,
    stalkerSerialNumber = source.stalkerSerialNumber.orEmpty(), stalkerDeviceId = source.stalkerDeviceId.orEmpty(),
    stalkerDeviceId2 = source.stalkerDeviceId2.orEmpty(), stalkerSignature = source.stalkerSignature.orEmpty(),
    syncLive = source.syncLive, syncMovies = draft.movies, syncSeries = draft.series, preferHls = source.preferHls,
    httpReferer = source.httpReferer.orEmpty(),
)

/** A playlist just added brings its guide along: on a phone it is fetched without a question, in the background. */
@Composable
internal fun PendingGuideEffect(vm: SettingsViewModel) {
    val state by vm.epgSync.collectAsStateWithLifecycle()
    LaunchedEffect(state) {
        when (state) {
            is EpgSyncUi.Ask -> vm.syncPendingEpg()
            EpgSyncUi.Done, is EpgSyncUi.Failed -> vm.dismissPendingEpg()
            else -> Unit
        }
    }
}
