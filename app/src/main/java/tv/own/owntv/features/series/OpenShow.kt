package tv.own.owntv.features.series

import androidx.compose.runtime.Composable
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.picks.LibraryTitle
import tv.own.owntv.core.picks.PageOf
import tv.own.owntv.features.title.LocalTitleDoor
import tv.own.owntv.features.title.MorePlace
import tv.own.owntv.features.title.MoreUi
import tv.own.owntv.features.title.rememberMore

/** A show whose page of details another one was opened from, with its place there. */
internal class OpenShow(val show: SeriesEntity, val place: MorePlace)

/** What stands under the details of [show]: another show takes its place, Back returns; a film opens in its section. */
@Composable
internal fun moreOfShow(
    vm: SeriesViewModel,
    show: SeriesEntity,
    tmdbId: Int?,
    isTmdb: Boolean,
    place: MorePlace,
): MoreUi? {
    val door = LocalTitleDoor.current
    return rememberMore(PageOf(null, show, tmdbId), isTmdb, place) { title ->
        if (title is LibraryTitle.Show) vm.openFrom(OpenShow(show, place), title.show) else door?.open?.invoke(title)
    }
}
