package tv.own.owntv.features.title

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.tv.material3.Text
import tv.own.owntv.R
import tv.own.owntv.core.picks.LibraryTitle
import tv.own.owntv.core.picks.MoreKind
import tv.own.owntv.core.picks.MoreRow
import tv.own.owntv.features.shell.components.VodPosterArt
import tv.own.owntv.features.shell.components.posterAbout
import tv.own.owntv.features.shell.sideKey
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.stage.StagePoster
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/** "Other parts", "Similar" or the playlist's own name of the group. */
@Composable
internal fun MoreRow.title(): String =
    name ?: stringResource(if (kind == MoreKind.PARTS) R.string.title_parts else R.string.title_like)

/** One card of a page, whichever row it stands in. */
internal fun LibraryTitle.key(row: String): String = "$row|${if (this is LibraryTitle.Show) "s" else "f"}$id"

/** Under the faces: what the pressed one plays in, then the other rows, each drawn when it comes near the screen. */
internal fun LazyListScope.moreStrips(more: MoreUi, edge: Dp, modifier: Modifier) {
    more.place.who?.let { who ->
        item(key = "actor") {
            val plays = more.place.plays
            when {
                plays == null -> note(stringResource(R.string.settings_loading), edge)
                plays.isEmpty() -> note(stringResource(R.string.title_actor_none, who.name), edge)
                else -> strip("actor|${who.name}", who.name, plays, more, edge, modifier)
            }
        }
    }
    more.place.rows.forEach { row ->
        item(key = "more-${row.kind}") { strip(row.kind.name, row.title(), row.titles, more, edge, modifier) }
    }
}

@Composable
private fun note(text: String, edge: Dp) = Text(
    text, Modifier.padding(start = edge, end = edge, bottom = UNDER.mpx),
    style = stageText(NOTE, MEDIUM), color = StageColors.Muted,
)

@Suppress("LongParameterList")
@Composable
private fun strip(id: String, name: String, titles: List<LibraryTitle>, more: MoreUi, edge: Dp, modifier: Modifier) {
    val place = more.place
    Column(modifier.padding(bottom = UNDER.mpx), Arrangement.spacedBy(16.mpx)) {
        Text(
            name, Modifier.padding(horizontal = edge), style = stageText(HEADING, BOLD), color = StageColors.Text,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        LazyRow(
            state = place.strip(id),
            contentPadding = PaddingValues(horizontal = edge),
            horizontalArrangement = Arrangement.spacedBy(GAP.mpx),
        ) {
            itemsIndexed(titles, key = { _, title -> title.key(id) }, contentType = { _, _ -> "poster" }) { i, title ->
                val key = title.key(id)
                StagePoster(
                    title = title.shownName, about = posterAbout(title.shownYear, title.rating),
                    width = WIDE.mpx, height = TALL.mpx,
                    onClick = {
                        place.at = key
                        more.open(title)
                    },
                    modifier = (if (place.at == key) Modifier.focusRequester(place.card) else Modifier)
                        .onPreviewKeyEvent { e ->
                            // Past the ends of a row the cursor would go to another row.
                            e.type == KeyEventType.KeyDown && when (e.sideKey) {
                                Key.DirectionLeft -> i == 0
                                Key.DirectionRight -> i == titles.lastIndex
                                else -> false
                            }
                        },
                ) { VodPosterArt(title.poster, OwnTVIcon.MOVIES) }
            }
        }
    }
}

private const val WIDE = 200
private const val TALL = 300
private const val GAP = 26
private const val UNDER = 44
private const val HEADING = 28
private const val NOTE = 24
private const val BOLD = 700
private const val MEDIUM = 600
