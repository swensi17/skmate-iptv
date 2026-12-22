package tv.own.owntv.features.series

/** The seasons as their tabs stand: numbered ones either way round, the specials (season 0) after them in both. */
internal fun seasonsInOrder(seasons: Collection<Int>, descending: Boolean): List<Int> {
    val numbered = seasons.filter { it != 0 }.distinct()
    val specials = if (0 in seasons) listOf(0) else emptyList()
    return (if (descending) numbered.sortedDescending() else numbered.sorted()) + specials
}
