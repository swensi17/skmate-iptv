package tv.own.owntv.core.epg

import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.matchName
import tv.own.owntv.core.repository.programmeKey

/** What [GuideAutoLink] made its links from, kept between runs: the same names give the same links. */
internal data class LinkKey(
    /** The playlists' channels and the guides' channels, by name and id. */
    val names: String,
    /** The channels the user hid: one shown again may need a guide. */
    val hidden: String,
    /** The guide channels that have programmes. */
    val filled: String,
) {
    enum class Step {
        NOTHING,

        /** The names are the same, only other guide channels have programmes now. */
        GAPS,

        /** Every channel without a guide is compared with every name in the guides. */
        ALL,
    }

    /** [guideCame]: right after a guide was downloaded. At the start of the app only new names are worth the work. */
    fun step(last: String?, force: Boolean, guideCame: Boolean): Step {
        val was = last?.split(SEPARATOR)?.takeIf { it.size == PARTS }
        return when {
            force || was == null || was[0] != names -> Step.ALL
            guideCame && was[1] != hidden -> Step.ALL
            guideCame && was[2] != filled -> Step.GAPS
            else -> Step.NOTHING
        }
    }

    fun written(): String = listOf(names, hidden, filled).joinToString(SEPARATOR)

    companion object {
        private const val SEPARATOR = "#"
        private const val PARTS = 3

        /** One number for [channels], whatever their order: another name, id or channel gives another number. */
        fun ofChannels(channels: List<ChannelEntity>): Long =
            channels.sumOf { programmeKey("${CustomizeKeys.channel(it)}\n${it.matchName}\n${it.epgChannelId.orEmpty()}", 0L) }

        fun ofGuides(candidates: List<GuideCandidate>): Long =
            candidates.sumOf { programmeKey("${it.epgChannelId}\n${it.names.sorted().joinToString("\n")}", it.rank.toLong()) }

        fun ofFilled(ids: Set<String>): Long = ids.sumOf { programmeKey(it, 0L) }
    }
}
