package tv.own.owntv.features.shell.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.features.more.ExtraLine
import tv.own.owntv.features.more.SettingsLines
import tv.own.owntv.features.more.SettingsPlace
import tv.own.owntv.features.more.extraOfLine
import tv.own.owntv.features.more.groupOfLine
import tv.own.owntv.features.more.helpPeek
import tv.own.owntv.features.remote.TelegramRemote
import tv.own.owntv.features.settings.LocalPagePeek
import tv.own.owntv.features.settings.LocalSettingsSide
import tv.own.owntv.features.settings.PageHead
import tv.own.owntv.features.settings.SIDE_ROW
import tv.own.owntv.features.settings.StageSettingsHeading
import tv.own.owntv.features.settings.StageSettingsNote
import tv.own.owntv.features.settings.UNTITLED_TOP
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.stage.ListFoot
import tv.own.owntv.ui.stage.LocalListRoom
import tv.own.owntv.ui.stage.fittedRow
import tv.own.owntv.ui.stage.rememberListRoom
import tv.own.owntv.ui.stage.textIcon
import tv.own.owntv.ui.theme.LocalInSettingsSheet
import tv.own.owntv.ui.theme.LocalStageAccentOverride
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/*
 * What a line of the settings list opens, shown beside the list while the cursor is on it. A section is its own page,
 * drawn out of reach of the cursor: the rows, their values and switches are the ones it opens with. It is drawn once
 * the cursor stands still, never on the way past.
 */

/** Draws the page of a section, by its number; the shell knows how. */
internal val LocalSectionPage = compositionLocalOf<(@Composable (Int) -> Unit)?> { null }

/** The settings list marks what is open beside it; a page only looked at is not open. */
@Suppress("FunctionNaming")
@Composable
internal fun MarksPlace(line: Int) {
    val isOpen = !LocalPagePeek.current
    SideEffect { if (isOpen) SettingsPlace.line = line }
}

/** A row by its name alone, for the pages that keep nothing set; without an [icon] a heading over the rows after it. */
internal class PeekRow(val icon: OwnTVIcon?, val title: Int, val name: String? = null)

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
internal fun SettingsPeek(line: Int, onOpen: (Int) -> Unit) {
    var shown by remember { mutableIntStateOf(line) }
    LaunchedEffect(line) {
        if (line == shown) return@LaunchedEffect
        delay(PEEK_REST_MS)
        shown = line
    }
    val group = groupOfLine(shown)
    val extra = extraOfLine(shown)
    val page = LocalSectionPage.current
    Box(Modifier.fillMaxSize()) {
        when {
            // It opens in the colours of the app, not of this sheet: its values are read in them here too.
            group != null -> CompositionLocalProvider(
                LocalPagePeek provides true,
                LocalStageAccentOverride provides null,
                LocalInSettingsSheet provides false,
            ) {
                key(group) { page?.invoke(group) }
            }
            extra != null -> NamedRows(extra, stringResource(SettingsLines[shown].title))
        }
        // The page under it is a picture: a click anywhere on it opens the page.
        Box(
            Modifier.fillMaxSize().focusProperties { canFocus = false }
                .clickable(remember { MutableInteractionSource() }, indication = null) { onOpen(shown) },
        )
    }
}

/** The pages that are no section: what they offer, by name. */
@Suppress("FunctionNaming")
@Composable
private fun NamedRows(extra: ExtraLine, title: String) {
    val rows = extraPeek(extra)
    val note = peekNote(extra)
    if (rows.isEmpty() && note == null) return
    Column(Modifier.fillMaxSize()) {
        // The guide's page has no title over its questions.
        if (extra == ExtraLine.HELP) Spacer(Modifier.height(UNTITLED_TOP.mpx)) else PageHead(title, tools = null)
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
