package tv.own.owntv.features.shell.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.autostart.sleepsLikeTv
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.device.Device
import tv.own.owntv.features.more.ExtraLine
import tv.own.owntv.features.more.SettingsLines
import tv.own.owntv.features.more.extraOfLine
import tv.own.owntv.features.more.groupOfLine
import tv.own.owntv.features.more.helpPeek
import tv.own.owntv.features.profiles.ProfilesViewModel
import tv.own.owntv.features.remote.TelegramRemote
import tv.own.owntv.features.settings.LocalSettingsSide
import tv.own.owntv.features.settings.PageHead
import tv.own.owntv.features.settings.RECORDING_SEARCH_ROWS
import tv.own.owntv.features.settings.SETTING_TITLE
import tv.own.owntv.features.settings.SIDE_ROW
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.features.settings.StageSettingsHeading
import tv.own.owntv.features.settings.StageSettingsNote
import tv.own.owntv.features.settings.UNTITLED_TOP
import tv.own.owntv.features.settings.VIDEO_QUICK_ROWS
import tv.own.owntv.features.settings.VideoGroup
import tv.own.owntv.features.settings.videoRowShown
import tv.own.owntv.features.title.TrailerDevice
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.stage.ListFoot
import tv.own.owntv.ui.stage.LocalListRoom
import tv.own.owntv.ui.stage.fittedRow
import tv.own.owntv.ui.stage.rememberListRoom
import tv.own.owntv.ui.stage.textIcon
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/*
 * What a section holds, by name, while the cursor is on its line in the settings list. Names and marks only: no values,
 * no switches, nothing read from the disk, so passing the list costs one small redraw once the cursor stands still.
 */

/** A row as the peek names it; without an [icon] it is a heading over the rows after it. */
internal class PeekRow(val icon: OwnTVIcon?, val title: Int, val name: String? = null)

/** A row of the settings root as it is drawn in [SettingsScreen]: a test holds the two together. */
internal class RootRef(val key: String, val group: SettingsGroup, val icon: OwnTVIcon, val title: Int)

/** How long the cursor stands on a line before its rows are shown: longer than between two steps of a held key. */
internal const val PEEK_REST_MS = 150L

/** As a row of a settings page has them. */
private const val ROW_INSET = 30
private const val ROW_GAP = 18
private const val ROW_ICON = 38
private const val ROW_TEXT = 26
private const val ROW_WEIGHT = 600

@Suppress("FunctionNaming")
@Composable
internal fun SettingsPeek(line: Int, settingsVm: SettingsViewModel, onOpen: (Int) -> Unit) {
    var shown by remember { mutableIntStateOf(line) }
    LaunchedEffect(line) {
        if (line == shown) return@LaunchedEffect
        delay(PEEK_REST_MS)
        shown = line
    }
    val rows = peekRows(shown, settingsVm)
    val note = extraOfLine(shown)?.let { peekNote(it) }
    if (rows.isEmpty() && note == null) return
    Column(
        Modifier.fillMaxSize().focusProperties { canFocus = false }
            .clickable(remember { MutableInteractionSource() }, indication = null) { onOpen(shown) },
    ) {
        // The guide's page has no title over its questions.
        if (extraOfLine(shown) == ExtraLine.HELP) Spacer(Modifier.height(UNTITLED_TOP.mpx))
        else PageHead(stringResource(SettingsLines[shown].title), tools = null)
        if (note != null) StageSettingsNote(note, null)
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).clipToBounds()) {
            CompositionLocalProvider(
                LocalListRoom provides rememberListRoom(maxHeight),
                LocalSettingsSide provides true,
            ) {
                val fits = (maxHeight / SIDE_ROW.mpx).toInt() + 1
                Column(Modifier.padding(top = ListFoot)) {
                    rows.take(fits).forEachIndexed { i, row -> PeekLine(row, first = i == 0) }
                }
            }
        }
    }
}

/** One row, where and as large as the page itself draws it. */
@Suppress("FunctionNaming")
@Composable
private fun PeekLine(row: PeekRow, first: Boolean) {
    val name = row.name ?: stringResource(row.title)
    if (row.icon == null) {
        StageSettingsHeading(name, null, first)
        return
    }
    Row(
        Modifier.fillMaxWidth().height(fittedRow(SIDE_ROW.mpx)).padding(horizontal = ROW_INSET.mpx),
        horizontalArrangement = Arrangement.spacedBy(ROW_GAP.mpx),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OwnTVIcon(row.icon, StageColors.Muted, Modifier.size(textIcon(ROW_ICON.mpx)))
        Text(
            name, style = stageText(ROW_TEXT, ROW_WEIGHT), color = StageColors.Text,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A page that is one thing and no list of rows says what it is for. */
@Composable
private fun peekNote(extra: ExtraLine): String? = when (extra) {
    ExtraLine.SYNC -> stringResource(R.string.more_sync_description)
    ExtraLine.TELEGRAM -> stringResource(R.string.settings_tg_remote_explanation, TelegramRemote.BOT)
    else -> null
}

@Composable
private fun peekRows(line: Int, settingsVm: SettingsViewModel): List<PeekRow> =
    when (val group = groupOfLine(line)?.let(SettingsGroup.entries::get)) {
        null -> extraOfLine(line)?.let(::extraPeek).orEmpty()
        SettingsGroup.PROFILE -> profilePeek()
        else -> sectionPeek(group, settingsVm)
    }

@Composable
private fun sectionPeek(group: SettingsGroup, settingsVm: SettingsViewModel): List<PeekRow> {
    val pinned by settingsVm.quickPinnedKeys.collectAsStateWithLifecycle()
    val sources by settingsVm.sources.collectAsStateWithLifecycle()
    val glass by settingsVm.glassConfig.collectAsStateWithLifecycle()
    val video = videoRowShown(settingsVm)
    val dark = !LocalStagePalette.current.isLight
    val context = LocalContext.current
    val sleeps = remember(context) { context.sleepsLikeTv() }
    return remember(group, pinned, sources.isEmpty(), glass.enabled, video, dark, sleeps) {
        groupPeek(group, pinned) { key ->
            when (key) {
                "catchup_sources" -> sources.isNotEmpty()
                "ambient_glow" -> dark && !glass.enabled
                "film_trailer" -> TrailerDevice.isAble
                "device_mode" -> Device.touch
                "close_on_sleep" -> sleeps
                else -> video(key)
            }
        }
    }
}

private fun extraPeek(extra: ExtraLine): List<PeekRow> = when (extra) {
    ExtraLine.BACKUP -> listOf(
        PeekRow(OwnTVIcon.DOWNLOADS, R.string.more_backup_save_here),
        PeekRow(OwnTVIcon.SEND, R.string.more_backup_send_other),
        PeekRow(OwnTVIcon.REFRESH, R.string.more_backup_restore_here),
        PeekRow(OwnTVIcon.PHONE, R.string.more_backup_restore_other),
    )
    ExtraLine.HELP -> helpPeek()
    ExtraLine.ABOUT -> listOf(
        PeekRow(OwnTVIcon.SEND, R.string.about_social_chat),
        PeekRow(OwnTVIcon.SEND, R.string.about_social_telegram),
        PeekRow(OwnTVIcon.CODE, R.string.about_social_code),
    )
    else -> emptyList()
}

@Composable
private fun profilePeek(): List<PeekRow> {
    val vm: ProfilesViewModel = koinViewModel()
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    return profiles.map { PeekRow(OwnTVIcon.PERSON, 0, it.name) } +
        PeekRow(OwnTVIcon.ADD, R.string.settings_profile_add)
}

/** The rows of [group] in the order its page draws them, those left out that [shown] says are not there now. */
internal fun groupPeek(group: SettingsGroup, pinned: List<String>, shown: (String) -> Boolean): List<PeekRow> {
    val video = group.video
    return when {
        group == SettingsGroup.QUICK -> pinned.mapNotNull { quickPeek(it) }
        group == SettingsGroup.DESIGN -> SettingsRepository.Design.entries.map {
            PeekRow(OwnTVIcon.LAYERS, designLabelRes(it))
        }
        video != null -> videoPeek(video, video.parts.size > 1, shown) + recordingPeek(group)
        else -> rootPeek(group, shown) + when (group) {
            SettingsGroup.APP -> videoPeek(VideoGroup.DIAGNOSTICS, heading = true, shown)
            SettingsGroup.LAYOUT -> videoPeek(VideoGroup.LISTS, heading = true, shown)
            SettingsGroup.GUIDE -> videoPeek(VideoGroup.GUIDE, heading = true, shown)
            else -> emptyList()
        }
    }
}

private fun quickPeek(key: String): PeekRow? =
    RootRefs.firstOrNull { it.key == key }?.let { PeekRow(it.icon, SETTING_TITLE[key] ?: it.title) }
        ?: VIDEO_QUICK_ROWS.firstOrNull { it.key == key }?.let { PeekRow(it.icon, SETTING_TITLE[key] ?: it.titleRes) }

private fun recordingPeek(group: SettingsGroup): List<PeekRow> {
    if (group != SettingsGroup.WATCHING) return emptyList()
    return listOf(PeekRow(null, R.string.recording_settings_group)) +
        RECORDING_SEARCH_ROWS.map { PeekRow(OwnTVIcon.REC, it) }
}

private fun videoPeek(video: VideoGroup, heading: Boolean, shown: (String) -> Boolean): List<PeekRow> =
    video.parts.flatMap { (title, sections) ->
        val rows = VIDEO_QUICK_ROWS.filter { it.section in sections && shown(it.key) }
            .map { PeekRow(it.icon, SETTING_TITLE[it.key] ?: it.titleRes) }
        if (heading && rows.isNotEmpty()) listOf(PeekRow(null, title)) + rows else rows
    }

private fun rootPeek(group: SettingsGroup, shown: (String) -> Boolean): List<PeekRow> {
    val refs = RootRefs.filter { it.group == group && shown(it.key) }
    val parts = partDefs(group)
    val claimed = parts.flatMap { it.keys }.toSet()
    if (parts.isEmpty()) {
        val heading = PeekRow(null, R.string.settings_sources_title).takeIf { group == SettingsGroup.SOURCES }
        return listOfNotNull(heading) + refs.map { it.peek() }
    }
    return parts.flatMap { part ->
        val rows = refs.filter { if (part.keys.isEmpty()) it.key !in claimed else it.key in part.keys }
        if (rows.isEmpty()) emptyList() else listOf(PeekRow(null, part.titleRes)) + rows.map { it.peek() }
    }
}

private fun RootRef.peek() = PeekRow(icon, SETTING_TITLE[key] ?: title)
