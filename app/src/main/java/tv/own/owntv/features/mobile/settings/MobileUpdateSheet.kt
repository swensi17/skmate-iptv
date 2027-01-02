@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.update.ReleaseNotes
import tv.own.owntv.core.update.UpdateManager
import tv.own.owntv.features.mobile.kit.MobileArt
import tv.own.owntv.features.mobile.kit.MobileArtwork
import tv.own.owntv.features.mobile.kit.MobileButton
import tv.own.owntv.features.mobile.kit.MobileChevron
import tv.own.owntv.features.mobile.kit.MobileRow
import tv.own.owntv.features.mobile.kit.MobileScroll
import tv.own.owntv.features.mobile.kit.MobileSheet
import tv.own.owntv.features.mobile.kit.MobileText
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.kit.lowWindow
import tv.own.owntv.features.shell.ShellViewModel
import tv.own.owntv.features.update.renderReleaseNotes
import tv.own.owntv.features.update.updateFailureText
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.StageColors

/** The same update states the TV shows, on a sheet. */
@Composable
internal fun MobileUpdateSheet(checkOnOpen: Boolean, onVersions: (() -> Unit)?, onDismiss: () -> Unit) {
    val manager: UpdateManager = koinInject()
    val state by manager.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { if (checkOnOpen) manager.check() }
    MobileSheet(stringResource(R.string.update_title), onDismiss) { close ->
        MobileScroll(Modifier.weight(1f, fill = false), Modifier.padding(horizontal = 16.dp)) {
            val failed = state is UpdateManager.State.Failed
            if (failed) Box(Modifier.fillMaxWidth().padding(bottom = 12.dp), contentAlignment = Alignment.Center) { MobileArtwork(MobileArt.UPDATE, if (lowWindow) 96.dp else 168.dp) }
            Text(
                state.line(manager.currentVersion), Modifier.fillMaxWidth(), style = MobileType.Body, color = StageColors.Text,
                textAlign = if (failed) TextAlign.Center else TextAlign.Start,
            )
            val told = (state as? UpdateManager.State.Available)?.info?.notes.orEmpty()
            val notes = remember(told) { ReleaseNotes.read(told) }
            if (notes.isNotEmpty()) {
                MobileText(renderReleaseNotes(notes, StageColors.Text), MobileType.Body, StageColors.Muted, Modifier.padding(top = 12.dp))
            }
        }
        if (onVersions != null) {
            MobileRow(
                stringResource(R.string.versions_title), { close(onVersions) }, Modifier.padding(top = 12.dp), icon = OwnTVIcon.HISTORY,
            ) { MobileChevron() }
        }
        val action: Pair<Int, () -> Unit>? = when (state) {
            is UpdateManager.State.Available -> R.string.update_now to { manager.downloadAndInstall() }
            is UpdateManager.State.Ready -> R.string.update_install to { manager.installReady() }
            is UpdateManager.State.Failed -> R.string.update_try_again to { manager.retry() }
            else -> null
        }
        if (action != null) {
            MobileButton(
                stringResource(action.first), action.second, Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp),
            )
        }
        MobileButton(
            stringResource(if (action == null) R.string.settings_close else R.string.update_later), { close {} },
            Modifier.fillMaxWidth().padding(16.dp), filled = false,
        )
    }
}

@Composable
private fun UpdateManager.State.line(current: String): String = when (this) {
    UpdateManager.State.Idle, UpdateManager.State.Checking -> stringResource(R.string.update_checking)
    UpdateManager.State.UpToDate -> stringResource(R.string.update_latest, current)
    is UpdateManager.State.Available -> stringResource(R.string.update_available_version, info.version, current)
    is UpdateManager.State.Downloading -> stringResource(R.string.update_downloading, percent)
    is UpdateManager.State.Ready -> stringResource(R.string.update_ready, info.version, current)
    is UpdateManager.State.Installing -> stringResource(R.string.update_preparing, percent)
    is UpdateManager.State.Failed -> updateFailureText(failure)
}

private const val CHECK_AFTER_MS = 5_000L

/** Looks for a newer version once a launch, when the setting says so, and speaks only when there is one. */
@Composable
internal fun StartupUpdate(shell: ShellViewModel, quiet: Boolean, onVersions: () -> Unit) {
    val manager: UpdateManager = koinInject()
    val settings: SettingsRepository = koinInject()
    val wanted by settings.updateCheckOnStart.collectAsStateWithLifecycle(initialValue = false)
    val state by manager.state.collectAsStateWithLifecycle()
    var asked by remember { mutableStateOf(false) }
    LaunchedEffect(wanted) {
        if (!wanted || shell.startupUpdateCheckDone) return@LaunchedEffect
        delay(CHECK_AFTER_MS)
        shell.startupUpdateCheckDone = true
        asked = true
        manager.checkByItself()
    }
    val offered = state is UpdateManager.State.Available || state is UpdateManager.State.Ready
    if (asked && quiet && offered) {
        MobileUpdateSheet(checkOnOpen = false, onVersions = onVersions) { asked = false }
    }
}
