package tv.own.owntv.features.mobile.vod

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.picks.LibraryTitle
import tv.own.owntv.core.picks.PageOf
import tv.own.owntv.features.mobile.MobileNav
import tv.own.owntv.features.mobile.MobilePlayback
import tv.own.owntv.features.mobile.MobileRoute
import tv.own.owntv.features.mobile.kit.LocalPagePlace
import tv.own.owntv.features.mobile.kit.MobileStrip
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.features.shell.PlayerMode
import tv.own.owntv.features.title.LocalTitleDoor
import tv.own.owntv.features.title.MorePlace
import tv.own.owntv.features.title.MoreUi
import tv.own.owntv.features.title.TitleDoor
import tv.own.owntv.features.title.key
import tv.own.owntv.features.title.rating
import tv.own.owntv.features.title.rememberMore
import tv.own.owntv.features.title.rememberTitleDoor
import tv.own.owntv.features.title.shownName
import tv.own.owntv.features.title.shownYear
import tv.own.owntv.features.title.title
import tv.own.owntv.ui.theme.StageColors

/** What stands under a page of a phone; another title opens over it. */
@Composable
internal fun phoneMore(page: PageOf, isTmdb: Boolean, place: MorePlace): MoreUi? {
    val door = LocalTitleDoor.current
    return rememberMore(page, isTmdb, place) { door?.open?.invoke(it) }
}

/** Under the faces: what the pressed one plays in, then the other rows. */
internal fun LazyListScope.phoneStrips(more: MoreUi) {
    more.place.who?.let { who ->
        item(key = "actor") {
            val plays = more.place.plays
            when {
                plays == null -> note(stringResource(R.string.settings_loading))
                plays.isEmpty() -> note(stringResource(R.string.title_actor_none, who.name))
                else -> strip("actor|${who.name}", who.name, plays, more)
            }
        }
    }
    more.place.rows.forEach { row ->
        item(key = "more-${row.kind}") { strip(row.kind.name, row.title(), row.titles, more) }
    }
}

@Composable
private fun note(text: String) = Text(
    text, Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp), style = MobileType.Body, color = StageColors.Muted,
)

@Composable
private fun strip(id: String, name: String, titles: List<LibraryTitle>, more: MoreUi) {
    Column(Modifier.padding(top = 24.dp), Arrangement.spacedBy(12.dp)) {
        Text(
            name, Modifier.padding(horizontal = 16.dp), style = MobileType.Heading, color = StageColors.Text,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        MobileStrip(
            state = more.place.strip(id), contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(titles, key = { it.key(id) }) { title ->
                val card = PosterCard(title.shownName, title.poster, posterLine(title.shownYear, title.rating))
                MobilePoster(card, { more.open(title) }, Modifier.width(116.dp))
            }
        }
    }
}

/**
 * The view model turns to [show] when its page is on top, and again when the page of another show over it is gone. What
 * TMDB knows of it, kept meanwhile.
 */
@Composable
internal fun openShow(vm: SeriesViewModel, show: SeriesEntity, fromPlayer: Boolean): MetadataCacheEntity? {
    val isTop = LocalPagePlace.current.top
    val again = remember(show.id) { booleanArrayOf(fromPlayer) }
    DisposableEffect(show.id, isTop) {
        if (isTop) {
            vm.onSeriesFocused(show)
            if (again[0]) vm.openPlaying(show) else vm.openSeries(show)
            again[0] = true
        }
        onDispose { }
    }
    val found by vm.selectedSeriesMeta.collectAsStateWithLifecycle()
    val kept = remember(show.id) { arrayOfNulls<MetadataCacheEntity>(1) }
    found?.takeIf { it.seriesId == show.id }?.cache?.let { kept[0] = it }
    return kept[0]
}

/** Another title's page over this one; from the player's own page the film that waited there is closed first. */
@Composable
internal fun phoneDoor(playback: MobilePlayback, nav: MobileNav): TitleDoor =
    rememberTitleDoor(playback.models.movies.pickScope, playback.models.series.pickScope) { title ->
        if (playback.mode == PlayerMode.FULLSCREEN) playback.close()
        nav.open(
            when (title) {
                is LibraryTitle.Film -> MobileRoute.Movie(title.film)
                is LibraryTitle.Show -> MobileRoute.Series(title.show)
            },
        )
    }
