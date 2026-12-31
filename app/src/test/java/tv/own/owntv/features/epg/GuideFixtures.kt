package tv.own.owntv.features.epg

import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity

internal const val MINUTE = 60_000L

internal fun channel(id: Long) =
    ChannelEntity(id = id, sourceId = 1, name = "Канал $id", streamUrl = "", number = id.toInt())

/** On from minute [from] to minute [to]. */
internal fun programme(from: Int, to: Int, title: String = "$from") = EpgProgrammeEntity(
    id = from + 1L, sourceId = 1, epgChannelId = "", startMs = from * MINUTE, stopMs = to * MINUTE, title = title,
)
