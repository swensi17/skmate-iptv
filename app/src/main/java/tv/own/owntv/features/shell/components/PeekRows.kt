package tv.own.owntv.features.shell.components

import tv.own.owntv.R
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.settings.RECORDING_SEARCH_ROWS
import tv.own.owntv.features.settings.SETTING_TITLE
import tv.own.owntv.features.settings.VIDEO_QUICK_ROWS
import tv.own.owntv.features.settings.VideoGroup
import tv.own.owntv.ui.components.OwnTVIcon

/** A row as the peek names it; without an [icon] it is a heading over the rows after it. */
internal class PeekRow(val icon: OwnTVIcon?, val title: Int, val name: String? = null)

/** A row of the settings root as it is drawn in [SettingsScreen]: a test holds the two together. */
internal class RootRef(val key: String, val group: SettingsGroup, val icon: OwnTVIcon, val title: Int)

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
        val rows = sections.flatMap { part -> VIDEO_QUICK_ROWS.filter { it.section == part && shown(it.key) } }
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
