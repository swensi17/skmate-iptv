package tv.own.owntv.features.more

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import tv.own.owntv.R
import tv.own.owntv.features.shell.components.SettingsStart
import tv.own.owntv.ui.components.OwnTVIcon

/** One line of the settings list: Search, a group, or one of [ExtraLine]. */
internal class SettingsLine(val icon: OwnTVIcon, val title: Int, val mark: String? = null)

/** What stands under the groups. [opens] is off for a line that asks or acts instead of opening a page. */
internal enum class ExtraLine(
    val icon: OwnTVIcon,
    val title: Int,
    val mark: String? = null,
    val opens: Boolean = true,
) {
    BACKUP(OwnTVIcon.DOWNLOADS, R.string.settings_short_backup, "backup"),
    SYNC(OwnTVIcon.PHONE, R.string.settings_short_sync, "sync"),
    TELEGRAM(OwnTVIcon.SEND, R.string.settings_short_telegram, "telegram"),
    HELP(OwnTVIcon.HELP, R.string.help_title, "help"),
    ABOUT(OwnTVIcon.CODE, R.string.settings_short_about, "about"),
    PROFILE(OwnTVIcon.PERSON, R.string.more_profile_switch, opens = false),
    EXIT(OwnTVIcon.POWER, R.string.common_exit, "exit", opens = false),
}

/** The whole settings list, top to bottom. A line is known by its place here. */
internal val SettingsLines: List<SettingsLine> by lazy {
    listOf(SettingsLine(OwnTVIcon.SEARCH, R.string.more_settings_search)) +
        SettingsCards.mapIndexed { i, card -> SettingsLine(card.icon, card.shortRes, GroupMarks.getOrNull(i)) } +
        ExtraLine.entries.map { SettingsLine(it.icon, it.title, it.mark) }
}

internal const val SEARCH_LINE = 0

/** The remote starts on the first group; Search is one press above it. */
internal const val FIRST_GROUP_LINE = 1

internal fun lineOfGroup(group: Int): Int = FIRST_GROUP_LINE + group

/** The group [line] opens; null for Search and for the lines under the groups. */
internal fun groupOfLine(line: Int): Int? = (line - FIRST_GROUP_LINE).takeIf { it in SettingsCards.indices }

internal fun extraOfLine(line: Int): ExtraLine? =
    ExtraLine.entries.getOrNull(line - FIRST_GROUP_LINE - SettingsCards.size)

/** ▶ leads into every line that has a page. */
internal fun lineOpens(line: Int): Boolean = extraOfLine(line)?.opens != false

/** How the settings open at [line]; null for a line that is More's own. */
internal fun startOfLine(line: Int): SettingsStart? = when {
    line == SEARCH_LINE -> SettingsStart(group = null, search = true)
    else -> groupOfLine(line)?.let { SettingsStart(it, search = false) }
}

/** Where the viewer is in the settings list: kept while its pages come and go beside it. */
internal object SettingsPlace {
    /** The line whose page is open, or was the last to be; null before any. */
    var line by mutableStateOf<Int?>(null)

    /** How far the list is scrolled, in pixels. */
    var scroll = 0

    /** A page was opened from the list, so the list comes back standing still. */
    var isBack = false

    /** The page being opened stood on the right by name already: its rows do not come in anew. */
    var isEntering = false
}
