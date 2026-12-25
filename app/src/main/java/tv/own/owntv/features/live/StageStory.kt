package tv.own.owntv.features.live

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.EpgNowNext
import tv.own.owntv.core.live.ProviderTags
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.features.home.timeLeftText
import tv.own.owntv.ui.stage.PartText
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/** The programme under the cursor in a channel's guide, with the channel it was read for. */
internal data class PickedProgramme(val channel: ChannelEntity, val programme: XtEpgEntry)

/** What the text under the picture tells about; [otherChannel] names its channel when the picture shows another. */
internal data class StageStory(val guide: EpgNowNext?, val otherChannel: String?)

/** The channel whose guide is being read, named under the picture of another one; null for the playing channel. */
internal val LocalStoryChannel = compositionLocalOf<String?> { null }

/**
 * The text follows the programme highlighted in the open guide ([guideId]) whichever channel plays; with none
 * highlighted there it tells what is [playing] in the picture. The picture itself never changes for it.
 */
internal fun stageStory(picked: PickedProgramme?, guideId: Long?, playingId: Long?, playing: EpgNowNext?): StageStory {
    val own = picked?.takeIf { it.channel.id == guideId } ?: return StageStory(playing, null)
    return StageStory(EpgNowNext(own.programme, null), otherChannelName(own.channel, playingId))
}

/** [channel]'s name when it is not the one in the picture. */
internal fun otherChannelName(channel: ChannelEntity, playingId: Long?): String? =
    if (channel.id == playingId) null else ProviderTags.parse(channel.name).name

/** The moment to count [programme]'s time left from: the recorded one on screen, else now; null when it is not on. */
internal fun momentWithin(programme: XtEpgEntry, recordedAt: Long?, now: Long): Long? =
    listOfNotNull(recordedAt, now).firstOrNull { it in programme.startMs until programme.stopMs }

/** Whose programme the text under the picture is about, over its title. */
@Composable
internal fun storyChannelLine(name: String, color: Color) {
    PartText(
        name, style = stageText(STORY_CHANNEL, STORY_CHANNEL_WEIGHT), color = color,
        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 6.mpx),
    )
}

/** How much of [programme] is left; nothing for one that is over or has not begun. */
@Composable
internal fun stageTimeLeft(programme: XtEpgEntry, recordedAt: Long?) {
    val at = momentWithin(programme, recordedAt, LiveClock.now.longValue) ?: return
    PartText(
        timeLeftText(minutesLeft(programme, at)),
        style = stageText(TIME_LEFT, TIME_LEFT_WEIGHT), color = StageColors.Muted,
        maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}

private const val STORY_CHANNEL = 19
private const val STORY_CHANNEL_WEIGHT = 700
private const val TIME_LEFT = 17
private const val TIME_LEFT_WEIGHT = 400
