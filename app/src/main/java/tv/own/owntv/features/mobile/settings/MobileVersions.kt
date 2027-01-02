@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.settings

import android.os.Build
import android.text.format.DateFormat
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Date
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.update.AppRelease
import tv.own.owntv.core.update.ReleaseAbi
import tv.own.owntv.core.update.ReleaseAge
import tv.own.owntv.core.update.ReleaseList
import tv.own.owntv.features.mobile.kit.MobileArt
import tv.own.owntv.features.mobile.kit.MobileCard
import tv.own.owntv.features.mobile.kit.MobileChevron
import tv.own.owntv.features.mobile.kit.MobileEmpty
import tv.own.owntv.features.mobile.kit.MobileFullPage
import tv.own.owntv.features.mobile.kit.MobileList
import tv.own.owntv.features.mobile.kit.MobileLoading
import tv.own.owntv.features.mobile.kit.MobileRow
import tv.own.owntv.features.mobile.kit.MobileScroll
import tv.own.owntv.features.mobile.kit.MobileText
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.kit.RowsWidth
import tv.own.owntv.features.mobile.kit.mobileAccent
import tv.own.owntv.features.update.AppRemoval
import tv.own.owntv.features.update.GoBackPlan
import tv.own.owntv.features.update.RestoreWay
import tv.own.owntv.features.update.SaveStep
import tv.own.owntv.features.update.VersionsViewModel
import tv.own.owntv.features.update.apkLine
import tv.own.owntv.features.update.backupLine
import tv.own.owntv.features.update.fetchesRestored
import tv.own.owntv.features.update.fileOf
import tv.own.owntv.features.update.rememberStoragePermission
import tv.own.owntv.features.update.restoreWay
import tv.own.owntv.features.update.runsOnPhone
import tv.own.owntv.features.update.withAccess
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.StageColors

/** Settings › Other versions: every release, and for an older one the steps that lead to it. */
@Composable
internal fun MobileVersions(onBack: () -> Unit) {
    val vm: VersionsViewModel = koinViewModel()
    var chosen by remember { mutableStateOf<AppRelease?>(null) }
    var last by remember { mutableStateOf<String?>(null) }
    var updating by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    val release = chosen
    if (release == null) {
        MobileFullPage(stringResource(R.string.versions_title), onBack, widest = RowsWidth) {
            VersionList(vm, list, last ?: vm.installed) { picked ->
                last = picked.version
                when (ReleaseList.ageOf(picked.version, vm.installed)) {
                    ReleaseAge.OLDER -> { vm.choose(picked); chosen = picked }
                    ReleaseAge.NEWER -> { vm.offerUpdate(picked); updating = true }
                    ReleaseAge.INSTALLED -> Unit
                }
            }
        }
    } else {
        MobileFullPage(release.version, { chosen = null }, widest = RowsWidth) { GoBackSteps(vm, release) }
    }
    if (updating) MobileUpdateSheet(checkOnOpen = false, onVersions = null) { updating = false }
}

@Composable
private fun VersionList(vm: VersionsViewModel, state: LazyListState, framed: String, onPick: (AppRelease) -> Unit) {
    val answer by vm.releases.collectAsStateWithLifecycle()
    val releases = answer?.getOrNull().orEmpty()
    if (answer == null) return MobileLoading()
    if (releases.isEmpty()) {
        return MobileEmpty(stringResource(R.string.versions_failed), MobileArt.UPDATE, action = stringResource(R.string.update_try_again), onAction = vm::load)
    }
    val dates = DateFormat.getMediumDateFormat(LocalContext.current)
    val accent = mobileAccent
    MobileList(Modifier.fillMaxSize(), state) {
        items(releases, key = { it.version }) { release ->
            val isInstalled = ReleaseList.ageOf(release.version, vm.installed) == ReleaseAge.INSTALLED
            val frame = if (ReleaseList.compare(release.version, framed) == 0) Modifier.border(2.dp, accent, RoundedCornerShape(4.dp)) else Modifier
            MobileRow(
                release.version, if (isInstalled) null else ({ onPick(release) }), frame,
                line = if (isInstalled) stringResource(R.string.versions_installed) else dates.format(Date(release.publishedAtMs)),
            ) { if (!isInstalled) MobileChevron() }
        }
    }
}

/** Two files saved, the app removed, the older one installed by hand and filled from the backup. */
@Composable
private fun GoBackSteps(vm: VersionsViewModel, release: AppRelease) {
    val context = LocalContext.current
    val plan by vm.plan.collectAsStateWithLifecycle()
    var asking by remember { mutableStateOf(false) }
    val allowed = rememberStoragePermission(vm::canWrite)
    val runs = remember(release) { runsOnPhone(release.version, ReleaseAbi.current(), Build.SUPPORTED_32_BIT_ABIS.isNotEmpty()) }
    MobileScroll(Modifier.fillMaxSize(), Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (!runs) {
            Note(stringResource(R.string.versions_not_for_phone), null)
            return@MobileScroll
        }
        Note(stringResource(R.string.versions_why), stringResource(R.string.versions_why_desc))
        if (!restoreWay(release.version).hasPhoneScreens) Note(stringResource(R.string.versions_no_phone_screens), null)
        MobileCard {
            MobileRow(
                stringResource(R.string.versions_backup), { if (plan.backup !is SaveStep.Working) allowed { asking = true } },
                line = backupLine(plan), icon = OwnTVIcon.BACKUP,
            ) { MobileChevron() }
            MobileRow(
                stringResource(R.string.versions_apk, release.version), { allowed { vm.saveApk(release) } },
                line = apkLine(plan.apk, release), icon = OwnTVIcon.DOWNLOADS,
            ) { MobileChevron() }
            MobileRow(
                stringResource(R.string.versions_remove), if (plan.mayRemove) ({ AppRemoval.ask(context) }) else null,
                line = stringResource(R.string.versions_remove_desc), icon = OwnTVIcon.TRASH,
                titleColor = if (plan.mayRemove) StageColors.Text else StageColors.Dim,
            ) { if (plan.mayRemove) MobileChevron() }
            MobileRow(
                stringResource(R.string.versions_install), null, icon = OwnTVIcon.FOLDER,
                line = stringResource(R.string.versions_install_desc, fileOf(plan.apk) ?: "v${release.version}.apk", vm.pageOf(release)),
            )
            MobileRow(stringResource(R.string.versions_restore), null, line = restoreLine(plan, release), icon = OwnTVIcon.REFRESH)
        }
    }
    if (asking) NewBackupPassword(onDone = { vm.saveBackup(it, release) }, onDismiss = { asking = false })
}

@Composable
private fun Note(title: String, line: String?) = Column(
    Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
) {
    MobileText(title, MobileType.Row, StageColors.Text)
    if (line != null) MobileText(line, MobileType.Line, StageColors.Muted, Modifier.padding(top = 4.dp))
}

/** The last step in the words of the version it happens in. */
@Composable
private fun restoreLine(plan: GoBackPlan, release: AppRelease): String {
    val file = fileOf(plan.backup) ?: VersionsViewModel.BACKUP_NAME
    val path = when (restoreWay(release.version)) {
        RestoreWay.FIRST_SCREEN -> listOf(R.string.setup_restore_a_backup)
        RestoreWay.TV_LOOK -> listOf(R.string.common_nav_settings, R.string.settings_device_mode, R.string.settings_device_tv, R.string.settings_short_backup)
        RestoreWay.ADD_PLAYLIST -> listOf(R.string.setup_add_playlist, R.string.setup_import)
        RestoreWay.TV_STEPS -> return withAccess(stringResource(R.string.versions_restore_desc, file), release.version)
    }
    val buttons = path.map { stringResource(it) }.joinToString(" › ")
    val line = stringResource(R.string.versions_restore_phone_desc, buttons, file)
    return when (restoreWay(release.version)) {
        // The system's own window gives the file there, with no access to ask for.
        RestoreWay.FIRST_SCREEN -> line
        RestoreWay.TV_LOOK -> listOfNotNull(
            withAccess(line, release.version),
            stringResource(R.string.versions_restore_phone_back),
            if (fetchesRestored(release.version)) null else stringResource(R.string.versions_restore_phone_update),
        ).joinToString(" ")
        else -> withAccess(line, release.version)
    }
}
