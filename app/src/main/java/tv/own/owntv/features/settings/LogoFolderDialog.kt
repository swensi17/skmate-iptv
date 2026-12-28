package tv.own.owntv.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.core.epg.EpgLogoStore
import tv.own.owntv.core.storage.StorageAccess
import tv.own.owntv.ui.components.BrowseMode
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.StorageBrowser
import tv.own.owntv.ui.stage.StagePopup
import tv.own.owntv.ui.stage.StagePopupIcon
import tv.own.owntv.ui.stage.StagePopupOption
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx

private const val SETTLE_MS = 60L
private const val WIDTH = 760

/** The folder's own name and how many logos it gave: the whole path does not fit beside a setting. */
@Composable
internal fun logoFolderName(place: String): String {
    val name = StorageAccess.folderLabel(place)?.trimEnd('/')?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        ?: return stringResource(R.string.logo_folder_none)
    val folder = EpgLogoStore.folder
    return if (folder.place == place) "$name (${folder.logos.size})" else name
}

/** Settings › Logo folder: straight to the folders with none chosen, else another one or none. */
@Suppress("FunctionNaming")
@Composable
internal fun LogoFolderDialog(place: String, onSet: (String) -> Unit, onDismiss: () -> Unit) {
    var browsing by remember { mutableStateOf(place.isBlank()) }
    if (browsing) {
        StorageBrowser(
            title = stringResource(R.string.logo_folder),
            mode = BrowseMode.FOLDER,
            onPick = {
                onSet(it.absolutePath)
                onDismiss()
            },
            onDismiss = { if (place.isBlank()) onDismiss() else browsing = false },
        )
        return
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(SETTLE_MS)
        runCatching { first.requestFocus() }
    }
    StagePopup(
        onDismiss = onDismiss,
        title = stringResource(R.string.logo_folder),
        body = StorageAccess.folderLabel(place),
        width = WIDTH.mpx,
    ) {
        StagePopupOption(
            title = stringResource(R.string.logo_folder_pick), onClick = { browsing = true },
            modifier = Modifier.focusRequester(first), leading = { StagePopupIcon(OwnTVIcon.FOLDER) },
        )
        StagePopupOption(
            title = stringResource(R.string.logo_folder_clear), danger = true,
            onClick = {
                onSet("")
                onDismiss()
            },
            leading = { StagePopupIcon(OwnTVIcon.TRASH, StageColors.Danger) },
        )
    }
}
