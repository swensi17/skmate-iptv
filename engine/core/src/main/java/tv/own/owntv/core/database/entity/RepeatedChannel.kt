package tv.own.owntv.core.database.entity

/** A channel that an earlier playlist of the same list has already (see `ChannelDao.repeats`): what the counts need. */
data class RepeatedChannel(
    val id: Long,
    val sourceId: Long,
    val categoryId: Long?,
    val catchup: Boolean,
)
