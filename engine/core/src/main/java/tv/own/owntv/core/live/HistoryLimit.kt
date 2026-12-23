package tv.own.owntv.core.live

/** How many recently watched channels the list shows. Only the view is cut: a larger number brings the rest back. */
object HistoryLimit {
    const val ALL = 0
    val CHOICES = listOf(ALL, 10, 20, 30, 50)

    /** The choice after [current], round and round. */
    fun next(current: Int): Int = CHOICES[(CHOICES.indexOf(current) + 1) % CHOICES.size]

    /** The rows to read under [limit]; [all] when there is none. */
    fun rows(limit: Int, all: Int): Int = if (limit > ALL) limit else all
}
