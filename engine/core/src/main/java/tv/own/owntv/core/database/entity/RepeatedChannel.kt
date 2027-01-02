package tv.own.owntv.core.database.entity

/** A channel that an earlier playlist of the same list has already (see `ChannelDao.repeats`): what the counts need. */
data class RepeatedChannel(
    val id: Long,
    val sourceId: Long,
    val categoryId: Long?,
    val catchup: Boolean,
)

/** A copy of a channel and the earlier one it repeats (see `ChannelDao.observePairs`); the name is the same. */
data class RepeatedPair(
    val id: Long,
    val sourceId: Long,
    val categoryId: Long?,
    val catchup: Boolean,
    val name: String,
    val remoteId: String?,
    /** What the group is kept under in its playlist, and its name, the same in both. */
    val groupKey: String?,
    val groupName: String?,
    val firstId: Long,
    val firstSourceId: Long,
    val firstRemoteId: String?,
    val firstGroupKey: String?,
)
