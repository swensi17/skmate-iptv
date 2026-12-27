@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.live.displayLabel
import tv.own.owntv.features.mobile.MobileNav
import tv.own.owntv.features.mobile.MobileRoute
import tv.own.owntv.features.mobile.kit.ChipSize
import tv.own.owntv.features.mobile.kit.MobileCard
import tv.own.owntv.features.mobile.kit.MobileChevron
import tv.own.owntv.features.mobile.kit.MobileChipStrip
import tv.own.owntv.features.mobile.kit.MobileFullPage
import tv.own.owntv.features.mobile.kit.MobileHaptics
import tv.own.owntv.features.mobile.kit.MobileRow
import tv.own.owntv.features.mobile.kit.MobileScroll
import tv.own.owntv.features.mobile.live.ColorDot
import tv.own.owntv.features.mobile.live.FixedTagMenu
import tv.own.owntv.features.mobile.live.FixedTags
import tv.own.owntv.features.mobile.live.TagColor
import tv.own.owntv.features.mobile.live.TagLook
import tv.own.owntv.features.mobile.live.TagPrefs
import tv.own.owntv.features.mobile.live.tagLook
import tv.own.owntv.features.mobile.live.tagMark
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.StageColors

/** How the tags over the lists look. An example of them stays on top while the rows under it scroll. */
@Composable
internal fun MobileTags(nav: MobileNav) {
    val look = tagLook()
    MobileFullPage(stringResource(R.string.tel_tags), nav::back) {
        Column(Modifier.fillMaxSize()) {
            Example(look)
            MobileScroll(Modifier.weight(1f), Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                LookCard(look)
                FixedCard(look)
                MobileCard(modifier = Modifier.padding(top = 12.dp)) {
                    MobileRow(stringResource(R.string.content_live_groups), { nav.open(MobileRoute.Groups(MediaType.LIVE)) }, icon = OwnTVIcon.LIST) { MobileChevron() }
                    if (look != TagLook()) {
                        MobileRow(
                            stringResource(R.string.mobile_gestures_reset), { TagPrefs.set(TagLook()) }, icon = OwnTVIcon.REFRESH, touch = MobileHaptics.DONE,
                        )
                    }
                }
            }
        }
    }
}

/** The tags as they will be, one of them chosen; another can be tried. */
@Composable
private fun Example(look: TagLook) {
    val news = stringResource(R.string.content_genre_news)
    val sport = stringResource(R.string.content_genre_sport)
    val all = remember(news, sport) {
        listOf(LiveRailItem(LiveKey.Favorites), LiveRailItem(LiveKey.History), LiveRailItem(LiveKey.All), LiveRailItem(LiveKey.Folder(1), news), LiveRailItem(LiveKey.Folder(2), sport))
    }
    var chosen by remember { mutableStateOf<LiveKey>(LiveKey.All) }
    val shown = look.arrange(all)
    MobileChipStrip(
        shown, shown.indexOfFirst { it.key == chosen }, { it.displayLabel() }, { chosen = it.key }, Modifier.fillMaxWidth(),
        PaddingValues(horizontal = 16.dp, vertical = 12.dp), look = look.chip, mark = { tagMark(it.key, look, look.colors[it.key]) },
    ) { it.key.toString() }
}

@Composable
private fun LookCard(look: TagLook) = MobileCard {
    PickRow(OwnTVIcon.TEXT_SIZE, stringResource(R.string.settings_size), look.size, ChipSize.entries, { stringResource(it.label()) }) { TagPrefs.set(look.copy(size = it)) }
    PickRow(
        OwnTVIcon.ASPECT, stringResource(R.string.tel_tag_shape), look.round, listOf(true, false),
        { stringResource(if (it) R.string.tel_tag_round else R.string.tel_tag_soft) },
    ) { TagPrefs.set(look.copy(round = it)) }
    PickRow(
        OwnTVIcon.LAYERS, stringResource(R.string.tel_tag_ground), look.filled, listOf(true, false),
        { stringResource(if (it) R.string.tel_tag_fill else R.string.tel_tag_outline) },
    ) { TagPrefs.set(look.copy(filled = it)) }
    PickRow(
        OwnTVIcon.PALETTE, stringResource(R.string.tel_tag_chosen), look.chosen, listOf<String?>(null) + TagColor.entries.map { it.hex },
        { hex -> stringResource(TagColor.entries.firstOrNull { it.hex == hex }?.label ?: R.string.settings_accent) }, { ColorDot(it, Modifier.padding(end = 14.dp)) },
    ) { TagPrefs.set(look.copy(chosen = it)) }
    SwitchRow(OwnTVIcon.FAVORITE, stringResource(R.string.tel_tag_icons), look.icons) { TagPrefs.set(look.copy(icons = it)) }
}

/** The tags every section has, in their order. A touch opens what can be done with one. */
@Composable
private fun FixedCard(look: TagLook) {
    var held by remember { mutableStateOf<LiveKey?>(null) }
    MobileCard(stringResource(R.string.tel_tag_order)) {
        look.order.forEach { key ->
            val off = key in look.hidden
            MobileRow(
                LiveRailItem(key).displayLabel(), { held = key }, titleColor = if (off) StageColors.Dim else StageColors.Text,
                line = if (off) stringResource(R.string.tel_tag_hidden) else null,
            ) {
                look.colors[key]?.let { ColorDot(it, Modifier.padding(end = 12.dp)) }
                MobileChevron()
            }
        }
    }
    held?.let { FixedTagMenu(it, LiveRailItem(it).displayLabel(), FixedTags, onDismiss = { held = null }) }
}

private fun ChipSize.label(): Int = when (this) {
    ChipSize.SMALL -> R.string.settings_subtitle_small
    ChipSize.NORMAL -> R.string.settings_subtitle_normal
    ChipSize.LARGE -> R.string.settings_subtitle_large
}
