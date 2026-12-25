@file:Suppress("FunctionNaming", "LongParameterList", "MatchingDeclarationName", "MaxLineLength")

package tv.own.owntv.features.mobile.vod

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import tv.own.owntv.R
import tv.own.owntv.features.mobile.kit.MobileButton
import tv.own.owntv.features.mobile.kit.MobileFullPage
import tv.own.owntv.features.mobile.kit.MobileIconButton
import tv.own.owntv.features.mobile.kit.MobileList
import tv.own.owntv.features.mobile.kit.MobileText
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.kit.mobileAccent
import tv.own.owntv.features.mobile.kit.wholeRow
import tv.own.owntv.features.shell.components.vodRating
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.formatTimestamp
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.StageColors

/** What is known about a film or a show. */
internal data class VodAbout(
    val title: String,
    val poster: String?,
    val backdrop: String?,
    val year: Int?,
    val rating: Double?,
    val minutes: Int?,
    val plot: String?,
)

private const val POSTER_RATIO = 2f / 3f
private val LowWindow = 480.dp

/** The page of a film or a show: its picture, what it is about, and under it whatever [more] adds. */
@Composable
internal fun VodPage(
    about: VodAbout,
    favourite: Boolean,
    onFavourite: () -> Unit,
    onBack: () -> Unit,
    watched: Boolean? = null,
    onWatched: () -> Unit = {},
    actions: @Composable () -> Unit = {},
    more: LazyListScope.() -> Unit = {},
) {
    MobileFullPage(
        "", onBack,
        actions = {
            if (watched != null) {
                MobileIconButton(
                    OwnTVIcon.CHECK, stringResource(if (watched) R.string.content_mark_unwatched else R.string.content_mark_watched), onWatched,
                    tint = if (watched) mobileAccent else StageColors.Muted,
                )
            }
            MobileIconButton(
                OwnTVIcon.FAVORITE, stringResource(if (favourite) R.string.content_remove_favourite else R.string.content_add_favourite), onFavourite,
                tint = if (favourite) mobileAccent else StageColors.Muted, filled = favourite,
            )
        },
    ) {
        MobileList(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            item { Header(about) }
            item { Box(Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) { actions() } }
            if (!about.plot.isNullOrBlank()) {
                item {
                    MobileText(
                        about.plot, MobileType.Body, StageColors.Body,
                        Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
            }
            more()
        }
    }
}

@Composable
private fun Header(about: VodAbout) {
    val low = LocalWindowInfo.current.containerDpSize.height < LowWindow
    Box(Modifier.wholeRow().fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
        if (about.backdrop != null) {
            Box(Modifier.matchParentSize()) {
                AsyncImage(about.backdrop, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                val page = LocalStagePalette.current.page
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(page.copy(alpha = 0.55f), page))))
            }
        }
        Row(
            Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            PosterArt(about.poster, about.title, Modifier.width(if (low) 72.dp else 116.dp).aspectRatio(POSTER_RATIO))
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                Text(about.title, style = MobileType.Title, color = StageColors.Text, maxLines = 5, overflow = TextOverflow.Ellipsis)
                val facts = listOfNotNull(
                    about.year?.toString(),
                    about.minutes?.let { stringResource(R.string.player_duration_minutes, it) },
                    about.rating?.let { "\u2605 " + vodRating(it) },
                ).joinToString("  \u00b7  ")
                if (facts.isNotEmpty()) {
                    Text(facts, style = MobileType.Line, color = StageColors.Muted, modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
    }
}

/** Play, or go on from where it was left and start again. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlayButtons(resumeMs: Long?, onPlay: (Long) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (resumeMs != null) {
            MobileButton(stringResource(R.string.content_resume_episode, formatTimestamp(resumeMs)), { onPlay(resumeMs) }, icon = OwnTVIcon.PLAY)
            MobileButton(stringResource(R.string.common_start_over), { onPlay(0L) }, filled = false)
        } else {
            MobileButton(stringResource(R.string.content_play), { onPlay(0L) }, icon = OwnTVIcon.PLAY)
        }
    }
}
