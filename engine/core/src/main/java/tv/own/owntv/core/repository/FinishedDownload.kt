package tv.own.owntv.core.repository

/**
 * A guide download that read its feed to the end at [endedAt]. A request made before that moment for the same guide and
 * the same channels was waiting for this very download, so it gets [written] instead of a second one.
 */
internal class FinishedDownload(
    private val storeId: Long,
    private val url: String,
    private val wanted: Long,
    private val endedAt: Long,
    val written: Int,
) {
    fun answers(storeId: Long, url: String, wanted: Long, askedAt: Long): Boolean =
        storeId == this.storeId && url == this.url && wanted == this.wanted && askedAt < endedAt
}

/** The channels a download keeps ([ids], null for all) and how far ahead, as one number: other wants, another number. */
internal fun guideWants(ids: Set<String>?, aheadMs: Long): Long =
    ids?.fold(programmeKey("", aheadMs + ids.size)) { sum, id -> sum + programmeKey(id, 0L) } ?: programmeKey("", -aheadMs)
