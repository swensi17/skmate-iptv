@file:Suppress("MaxLineLength")

package tv.own.owntv.features.mobile.away

import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import tv.own.owntv.core.content.AdultCategoryClassifier
import tv.own.owntv.core.content.AdultLock
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.features.mobile.MobilePlayback
import tv.own.owntv.player.MediaMeta
import tv.own.owntv.player.PlaybackEngine

/** The phone's playback seen from outside of the app. Nothing here may wait for a frame: off screen there are none. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class PhoneAway(private val playback: MobilePlayback, private val groups: CategoryDao) : AwayPlayer {
    private val live = playback.models.live

    override val engine: Flow<PlaybackEngine?> =
        combine(snapshotFlow { playback.shown }, live.liveOnExo) { _, _ -> now() }.distinctUntilChanged()

    override val aspect: Flow<Float?> = live.liveOnExo
        .flatMapLatest { if (it) live.previewEngine.videoAspect else playback.player.videoAspect }

    private val meta: Flow<MediaMeta> = engine.filterNotNull().flatMapLatest { it.currentMeta }

    override val cards: Flow<AwayCard> = snapshotFlow { playback.source }
        .flatMapLatest { if (it == MainSection.LIVE_TV) channelCards() else filmCards(it) }
        .distinctUntilChanged()

    override fun now(): PlaybackEngine? = when {
        !playback.shown -> null
        live.liveOnExo.value -> live.previewEngine
        else -> playback.mpv
    }

    override fun step(by: Int) {
        val engine = now() ?: return
        when {
            playback.live -> live.zap(by)
            by > 0 -> engine.next()
            else -> engine.previous()
        }
    }

    override fun close() = playback.close()

    private fun channelCards(): Flow<AwayCard> = live.previewChannel.filterNotNull()
        .distinctUntilChanged { a, b -> a.id == b.id && a.name == b.name }
        .flatMapLatest { channel -> if (hides(channel)) flowOf(AwayCard.hidden(steps = true)) else named(channel) }

    private fun named(channel: ChannelEntity): Flow<AwayCard> =
        combine(meta, live.catchupActive, live.archiveNowNext, live.zapGuide) { meta, archive, recorded, guide ->
            val line = awayLine(channel.name, archive, meta.title to meta.subtitle, recorded?.now?.title, guide?.now?.title)
            AwayCard(channel.name, line, channel.displayLogoUrl, steps = true)
        }

    private fun filmCards(section: MainSection?): Flow<AwayCard> = meta.map { meta ->
        val group = when (section) {
            MainSection.MOVIES -> playback.models.movies.playingMovie.value?.categoryId
            MainSection.SERIES -> playback.models.series.playingSeries.value?.categoryId
            else -> null
        }
        val steps = section == MainSection.SERIES
        val adult = isAdult(group) || listOf(meta.title, meta.subtitle).any(AdultCategoryClassifier::isAdultChannel)
        if (adult && guarded) AwayCard.hidden(steps) else AwayCard(meta.title, meta.subtitle, meta.logoUrl, steps)
    }

    /** Under the PIN even once it was typed: the notification is seen by whoever holds the phone. */
    private val guarded: Boolean get() = AdultLock.isEnabled || AdultLock.kidsProfiles.value.isNotEmpty()

    private suspend fun hides(channel: ChannelEntity): Boolean =
        (guarded && (live.isAdultChannel(channel) || isAdult(channel.categoryId))) || !live.isVisibleToActiveProfile(channel)

    private suspend fun isAdult(group: Long?): Boolean = group != null && AdultCategoryClassifier.isAdult(groups.getById(group)?.name)
}
