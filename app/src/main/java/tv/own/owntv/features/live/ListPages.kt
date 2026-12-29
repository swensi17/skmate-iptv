package tv.own.owntv.features.live

import androidx.paging.PagingConfig

/**
 * How the channels list is read. A small first page, so a group's first rows show at once on a weak box. Then pages of
 * [PAGE_ROWS] asked for a whole page ahead: a held page key runs past two hundred rows a second, and with 25 rows in
 * hand it got to rows not read yet. Each page costs one read of the channels and one of their programmes.
 */
internal val ListPages = PagingConfig(
    pageSize = PAGE_ROWS,
    prefetchDistance = PAGE_ROWS,
    initialLoadSize = FIRST_ROWS,
    maxSize = PAGE_ROWS * PAGES_HELD,
)

private const val PAGE_ROWS = 100
private const val FIRST_ROWS = 60

/** Kept in memory: the way back up a long list is read again only past these. */
private const val PAGES_HELD = 6
