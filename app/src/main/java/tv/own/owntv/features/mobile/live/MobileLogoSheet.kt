@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.live

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.epg.EpgLogoStore
import tv.own.owntv.core.epg.GuideCandidate
import tv.own.owntv.core.epg.GuidePick
import tv.own.owntv.core.epg.LogoFiles
import tv.own.owntv.core.epg.OwnLogo
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.storage.StorageAccess
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.mobile.kit.MobileButton
import tv.own.owntv.features.mobile.kit.MobileField
import tv.own.owntv.features.mobile.kit.MobileGroup
import tv.own.owntv.features.mobile.kit.MobileList
import tv.own.owntv.features.mobile.kit.MobileListSheet
import tv.own.owntv.features.mobile.kit.MobileRow
import tv.own.owntv.features.mobile.kit.MobileSearchField
import tv.own.owntv.features.mobile.kit.MobileSheet
import tv.own.owntv.features.mobile.kit.MobileText
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.kit.mobileAccent
import tv.own.owntv.ui.components.ChannelLogoTile
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVSpinner
import tv.own.owntv.ui.components.TvNotices
import tv.own.owntv.ui.components.rememberPicturePicker
import tv.own.owntv.ui.theme.StageColors

private enum class LogoPart { WAYS, FOLDER, LINK }

private const val TYPING_PAUSE_MS = 250L
private const val NOTICE_MS = 2_200L

/** The system's window for a folder. What it gave may be read after a restart too. */
@Composable
internal fun rememberLogoFolderPicker(onPick: (String) -> Unit): () -> Unit {
    val files = koinInject<LogoFiles>()
    val problem = stringResource(R.string.files_no_access)
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) {
            if (files.keepAccess(tree)) onPick(tree.toString()) else TvNotices.show(problem, null, NOTICE_MS)
        }
    }
    return { if (runCatching { ask.launch(null) }.isFailure) TvNotices.show(problem, null, NOTICE_MS) }
}

/** The channel's own logo: a picture from the phone, one of the folder of logos, the guide's, or a link. */
@Composable
internal fun MobileLogoSheet(channel: ChannelEntity, vm: LiveViewModel, onDismiss: () -> Unit) {
    val files = koinInject<LogoFiles>()
    val settings = koinInject<SettingsRepository>()
    val scope = rememberCoroutineScope()
    val badFile = stringResource(R.string.logo_bad_file)
    var part by remember { mutableStateOf(LogoPart.WAYS) }
    var going by remember { mutableStateOf(LogoPart.WAYS) }
    val set: (String?) -> Unit = {
        vm.setChannelLogo(channel, it)
        onDismiss()
    }
    val keep: (Uri) -> Unit = { picture ->
        scope.launch {
            val kept = files.keep(picture)
            if (kept != null) set(kept) else TvNotices.show(badFile, null, NOTICE_MS)
        }
    }
    val pickPicture = rememberPicturePicker(onMissing = { TvNotices.show(badFile, null, NOTICE_MS) }, onPick = keep)
    val pickFolder = rememberLogoFolderPicker { tree ->
        scope.launch {
            settings.setLogoFolder(tree)
            EpgLogoStore.readFolderAgain()
            part = LogoPart.FOLDER
        }
    }
    when (part) {
        LogoPart.WAYS -> LogoWaysSheet(
            channel, vm, onFile = pickPicture, onFolder = pickFolder, onPart = { going = it }, onPick = set,
            onClosed = { if (going == LogoPart.WAYS) onDismiss() else part = going },
        )
        LogoPart.FOLDER -> FolderLogosSheet(channel, vm, onPick = keep, onFolder = pickFolder, onDismiss = onDismiss)
        LogoPart.LINK -> LogoLinkSheet(vm.ownChannelLogo(channel).takeIf(OwnLogo::isLink).orEmpty(), onDone = set, onDismiss = onDismiss)
    }
}

/** The system's windows open over this sheet, which stays until a picture is picked: closed, it could not take the answer. */
@Suppress("LongParameterList")
@Composable
private fun LogoWaysSheet(
    channel: ChannelEntity,
    vm: LiveViewModel,
    onFile: () -> Unit,
    onFolder: () -> Unit,
    onPart: (LogoPart) -> Unit,
    onPick: (String?) -> Unit,
    onClosed: () -> Unit,
) {
    val place by koinInject<SettingsRepository>().logoFolder.collectAsStateWithLifecycle("")
    val hasGuideLogo = EpgLogoStore.guideLogoFor(channel) != null
    MobileListSheet(stringResource(R.string.content_channel_logo), onClosed) { close ->
        item { MobileRow(stringResource(R.string.logo_from_file), onFile, icon = OwnTVIcon.IMAGE) }
        item {
            MobileRow(
                stringResource(R.string.logo_from_folder),
                {
                    if (place.isBlank()) {
                        onFolder()
                    } else {
                        onPart(LogoPart.FOLDER)
                        close {}
                    }
                },
                line = StorageAccess.folderLabel(place) ?: stringResource(R.string.logo_folder_none), icon = OwnTVIcon.FOLDER,
            )
        }
        item {
            MobileRow(
                stringResource(R.string.settings_logo_source_guide), if (hasGuideLogo) ({ onPick(OwnLogo.GUIDE) }) else null,
                line = if (hasGuideLogo) null else stringResource(R.string.logo_guide_none), icon = OwnTVIcon.EPG,
                titleColor = if (hasGuideLogo) StageColors.Text else StageColors.Dim,
            )
        }
        item {
            MobileRow(
                stringResource(R.string.logo_from_link),
                {
                    onPart(LogoPart.LINK)
                    close {}
                },
                icon = OwnTVIcon.NETWORK,
            )
        }
        if (vm.ownChannelLogo(channel).isNotEmpty()) {
            item { MobileRow(stringResource(R.string.logo_usual), { onPick(null) }, icon = OwnTVIcon.REFRESH) }
        }
    }
}

/** The folder of logos: those called like the channel first, then all of them, with a search. */
@Composable
private fun FolderLogosSheet(channel: ChannelEntity, vm: LiveViewModel, onPick: (Uri) -> Unit, onFolder: () -> Unit, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val place by koinInject<SettingsRepository>().logoFolder.collectAsStateWithLifecycle("")
    val found by produceState<GuidePick?>(null, query, place) {
        if (value != null) delay(TYPING_PAUSE_MS)
        value = vm.folderLogos(channel, query)
    }
    MobileSheet(channel.name, onDismiss) {
        MobileSearchField(query, { query = it }, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), hint = stringResource(R.string.logo_search))
        MobileList(Modifier.fillMaxWidth().weight(1f)) {
            val pick = found
            when {
                pick == null -> item {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { OwnTVSpinner(sizeDp = 32, color = mobileAccent) }
                }
                pick.isEmpty -> item {
                    MobileText(
                        if (query.isBlank()) stringResource(R.string.logo_folder_empty) else stringResource(R.string.search_nothing_found, query),
                        MobileType.Body, StageColors.Muted, Modifier.padding(16.dp),
                    )
                }
                else -> {
                    items(pick.similar, key = { "~" + it.epgChannelId }) { LogoRow(it, onPick) }
                    if (pick.similar.isNotEmpty() && pick.others.isNotEmpty()) item { MobileGroup(stringResource(R.string.logo_all)) }
                    items(pick.others, key = { it.epgChannelId }) { LogoRow(it, onPick) }
                }
            }
        }
        MobileButton(stringResource(R.string.logo_folder_pick), onFolder, Modifier.fillMaxWidth().padding(16.dp), filled = false)
    }
}

@Composable
private fun LogoRow(logo: GuideCandidate, onPick: (Uri) -> Unit) = MobileRow(
    logo.displayName.orEmpty(), { onPick(logo.epgChannelId.toUri()) },
    lead = {
        ChannelLogoTile(logo.epgChannelId, Modifier.padding(end = 16.dp).size(width = 56.dp, height = 40.dp)) {
            OwnTVIcon(OwnTVIcon.IMAGE, StageColors.Dim, Modifier.size(24.dp))
        }
    },
)

@Composable
private fun LogoLinkSheet(initial: String, onDone: (String?) -> Unit, onDismiss: () -> Unit) {
    var link by remember { mutableStateOf(initial) }
    MobileSheet(stringResource(R.string.content_channel_logo), onDismiss) { close ->
        MobileField(
            stringResource(R.string.content_channel_logo_link), link, { link = it }, Modifier.padding(horizontal = 16.dp),
            keyboard = KeyboardType.Uri, last = true, first = true,
        )
        MobileButton(stringResource(R.string.common_save), { close { onDone(link.trim()) } }, Modifier.fillMaxWidth().padding(16.dp))
    }
}
