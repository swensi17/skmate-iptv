package tv.own.owntv.player

/**
 * Tells a slideshow from a hiccup. Fed the decoder's running counts of decoded and lost pictures; says yes once
 * [windows] windows of [windowMs] in a row each lost at least [perSecond] pictures a second and [sharePercent] of
 * those decoded. A counter that goes back (a new stream) starts afresh; [reset] forgets everything.
 */
internal class FrameLossMeter(
    private val windowMs: Long = 8_000L,
    private val perSecond: Int = 2,
    private val sharePercent: Int = 10,
    private val windows: Int = 2,
) {
    private var baseDecoded = -1
    private var baseLost = 0
    private var baseAt = 0L
    private var lossy = 0

    /** The window the last [sample] closed, if it lost too much, for the log: pictures lost, decoded, and seconds. */
    var lastLoss: Triple<Int, Int, Int>? = null
        private set

    fun reset() { baseDecoded = -1; lossy = 0; lastLoss = null }

    fun sample(decoded: Int, lost: Int, atMs: Long): Boolean {
        lastLoss = null
        if (baseDecoded < 0 || decoded < baseDecoded || lost < baseLost) {
            if (baseDecoded >= 0) lossy = 0
            baseDecoded = decoded; baseLost = lost; baseAt = atMs
            return false
        }
        val spanMs = atMs - baseAt
        if (spanMs < windowMs) return false
        val lostNow = lost - baseLost
        val decodedNow = decoded - baseDecoded
        baseDecoded = decoded; baseLost = lost; baseAt = atMs
        val bad = lostNow * MS_PER_SECOND >= perSecond * spanMs && lostNow * PERCENT >= decodedNow * sharePercent
        lossy = if (bad) lossy + 1 else 0
        lastLoss = if (bad) Triple(lostNow, decodedNow, (spanMs / MS_PER_SECOND).toInt()) else null
        return lossy >= windows
    }

    private companion object {
        const val MS_PER_SECOND = 1_000L
        const val PERCENT = 100
    }
}
