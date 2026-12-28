package tv.own.owntv.features.live

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.epg.EpgLogoStore
import tv.own.owntv.core.epg.LogoFiles
import tv.own.owntv.core.epg.LogoFolder
import tv.own.owntv.core.epg.OwnLogo
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.storage.StorageAccess
import tv.own.owntv.ui.components.BrowseMode
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.StorageBrowser
import tv.own.owntv.ui.components.TextInputDialog
import tv.own.owntv.ui.components.rememberPicturePicker
import tv.own.owntv.ui.stage.StagePopup
import tv.own.owntv.ui.stage.StagePopupIcon
import tv.own.owntv.ui.stage.StagePopupOption
import tv.own.owntv.ui.theme.mpx

private enum class LogoStep { WAYS, FILE, FOLDER, PICK, LINK }

private const val SETTLE_MS = 60L
private const val WIDTH = 760

/** A channel's own logo: a picture from this device, one of the folder of logos, the guide's, or a link. */
@Suppress("FunctionNaming")
@Composable
internal fun ChannelLogoDialog(vm: LiveViewModel, channel: ChannelEntity, onDismiss: () -> Unit) {
    val files = koinInject<LogoFiles>()
    val settings = koinInject<SettingsRepository>()
    val scope = rememberCoroutineScope()
    var step by remember(channel.id) { mutableStateOf(LogoStep.WAYS) }
    var failed by remember(channel.id) { mutableStateOf(false) }
    val finish: (String?) -> Unit = {
        vm.setChannelLogo(channel, it)
        onDismiss()
    }
    val keep: (Uri) -> Unit = { picture ->
        scope.launch {
            val kept = files.keep(picture)
            failed = kept == null
            if (kept != null) finish(kept) else step = LogoStep.WAYS
        }
    }
    val askPicture = rememberPicturePicker(onMissing = { step = LogoStep.FILE }, onPick = keep)
    when (step) {
        LogoStep.WAYS -> LogoWays(
            vm, channel, failed,
            onFile = askPicture, onStep = { step = it }, onPick = finish, onDismiss = onDismiss,
        )
        LogoStep.FILE -> StorageBrowser(
            title = stringResource(R.string.content_channel_logo),
            mode = BrowseMode.FILE,
            fileExtensions = LogoFolder.PICTURES,
            onPick = { keep(Uri.fromFile(it)) },
            onDismiss = { step = LogoStep.WAYS },
        )
        LogoStep.FOLDER -> StorageBrowser(
            title = stringResource(R.string.logo_folder),
            mode = BrowseMode.FOLDER,
            onPick = {
                scope.launch {
                    settings.setLogoFolder(it.absolutePath)
                    EpgLogoStore.readFolderAgain()
                    step = LogoStep.PICK
                }
            },
            onDismiss = { step = LogoStep.WAYS },
        )
        LogoStep.PICK -> PickByNameDialog(
            look = folderLook(channel),
            current = null,
            load = { vm.folderLogos(channel, it) },
            onPick = { keep(it.toUri()) },
            onDismiss = { step = LogoStep.WAYS },
            second = R.string.logo_folder_pick to { step = LogoStep.FOLDER },
        )
        LogoStep.LINK -> LogoLink(vm.ownChannelLogo(channel), onConfirm = finish, onDismiss = { step = LogoStep.WAYS })
    }
}

@Suppress("FunctionNaming")
@Composable
private fun LogoLink(current: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) = TextInputDialog(
    title = stringResource(R.string.content_channel_logo),
    initial = current.takeIf(OwnLogo::isLink).orEmpty(),
    hint = stringResource(R.string.content_channel_logo_hint),
    label = stringResource(R.string.content_channel_logo_link),
    onConfirm = onConfirm,
    onDismiss = onDismiss,
)

/** The folder's list as the "Match EPG" window shows its own: the file's name and the picture. */
@Composable
private fun folderLook(channel: ChannelEntity) = PickLook(
    title = stringResource(R.string.logo_folder),
    subtitle = channel.name,
    search = stringResource(R.string.logo_search),
    all = stringResource(R.string.logo_all),
    empty = stringResource(R.string.logo_folder_empty),
    nothing = { stringResource(R.string.search_nothing_found, it) },
    logo = { it.epgChannelId },
)

@Suppress("FunctionNaming", "LongParameterList")
@Composable
private fun LogoWays(
    vm: LiveViewModel,
    channel: ChannelEntity,
    failed: Boolean,
    onFile: () -> Unit,
    onStep: (LogoStep) -> Unit,
    onPick: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val place by koinInject<SettingsRepository>().logoFolder.collectAsStateWithLifecycle("")
    val hasGuideLogo = EpgLogoStore.guideLogoFor(channel) != null
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(SETTLE_MS)
        runCatching { first.requestFocus() }
    }
    StagePopup(
        onDismiss = onDismiss,
        title = stringResource(R.string.content_channel_logo),
        body = if (failed) stringResource(R.string.logo_bad_file) else channel.name,
        width = WIDTH.mpx,
    ) {
        StagePopupOption(
            title = stringResource(R.string.logo_from_file),
            onClick = onFile,
            modifier = Modifier.focusRequester(first),
            leading = { StagePopupIcon(OwnTVIcon.IMAGE) },
        )
        StagePopupOption(
            title = stringResource(R.string.logo_from_folder),
            subtitle = StorageAccess.folderLabel(place) ?: stringResource(R.string.logo_folder_none),
            onClick = { onStep(if (place.isBlank()) LogoStep.FOLDER else LogoStep.PICK) },
            leading = { StagePopupIcon(OwnTVIcon.FOLDER) },
        )
        StagePopupOption(
            title = stringResource(R.string.settings_logo_source_guide),
            subtitle = if (hasGuideLogo) null else stringResource(R.string.logo_guide_none),
            enabled = hasGuideLogo,
            onClick = { onPick(OwnLogo.GUIDE) },
            leading = { StagePopupIcon(OwnTVIcon.EPG) },
        )
        StagePopupOption(
            title = stringResource(R.string.logo_from_link), onClick = { onStep(LogoStep.LINK) },
            leading = { StagePopupIcon(OwnTVIcon.NETWORK) },
        )
        if (vm.ownChannelLogo(channel).isNotEmpty()) {
            StagePopupOption(
                title = stringResource(R.string.logo_usual), onClick = { onPick(null) },
                leading = { StagePopupIcon(OwnTVIcon.REFRESH) },
            )
        }
    }
}
