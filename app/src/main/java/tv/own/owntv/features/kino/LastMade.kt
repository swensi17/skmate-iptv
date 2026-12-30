package tv.own.owntv.features.kino

/** What was made last, given again while all it was made from is the same: the hall opened again is not made anew. */
internal class LastMade<T : Any> {
    private var from: List<Any?> = emptyList()
    private var made: T? = null

    @Synchronized
    fun of(vararg parts: Any?, make: () -> T): T {
        val now = parts.asList()
        made?.takeIf { from == now }?.let { return it }
        return make().also {
            from = now
            made = it
        }
    }
}
