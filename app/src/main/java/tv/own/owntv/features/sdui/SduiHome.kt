package tv.own.owntv.features.sdui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.delay
import org.json.JSONObject
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.home.GuideSliceState
import tv.own.owntv.core.launcher.LauncherContinuationItem
import tv.own.owntv.core.launcher.LauncherContinuationKind
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.features.home.HomeViewModel

/** The Home page an assistant drew. The side menu is the shell's own, so Settings stays one press away. */
@Composable
internal fun SduiHome(
    root: JSONObject,
    vm: HomeViewModel,
    profileName: String,
    contentStart: Dp,
    onPlayChannel: (Long) -> Unit,
    onPlayMovie: (Long, Long) -> Unit,
    onPlayEpisode: (Long, Long, Long) -> Unit,
    onOpenMovie: (MovieEntity) -> Unit,
    onOpenSeries: (SeriesEntity) -> Unit,
    onOpenSection: (MainSection) -> Unit,
    onChildFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    var now by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(CLOCK_MS); now = System.currentTimeMillis() } }
    val continues = remember(state.continueMovies, state.continueSeries) { state.continueMovies + state.continueSeries }
    val data = remember(state, now, profileName) {
        val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(now))
        val date = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(now))
        SduiData(
            values = mapOf(
                "profile.name" to profileName, "clock.time" to time, "clock.date" to date,
                "state.hasContinue" to continues.isNotEmpty(), "state.hasRecent" to state.recentLive.isNotEmpty(),
                "state.hasFavoriteChannels" to state.favoriteLive.isNotEmpty(),
                "state.hasFavoriteMovies" to state.favoriteMovies.isNotEmpty(),
                "state.hasFavoriteSeries" to state.favoriteSeries.isNotEmpty(),
            ),
            lists = mapOf(
                "continueWatching" to continues.map { continueItem(it) },
                "recentChannels" to state.recentLive.map { channelItem(it, state.recentGuide, now) },
                "favoriteChannels" to state.favoriteLive.map { channelItem(it, state.favoriteGuide, now) },
                "favoriteMovies" to state.favoriteMovies.map { mapOf("id" to it.id.toString(), "title" to it.name, "image" to it.posterUrl.orEmpty(), "year" to (it.year?.toString() ?: "")) },
                "favoriteSeries" to state.favoriteSeries.map { mapOf("id" to it.id.toString(), "title" to it.name, "image" to it.posterUrl.orEmpty(), "year" to (it.year?.toString() ?: "")) },
            ),
            onAction = { action, args ->
                when (action) {
                    // Only a channel the page lists (so a hidden or locked one cannot be reached by a number).
                    "open_channel" -> (state.recentLive + state.favoriteLive).firstOrNull { it.id.toString() == args["id"] }?.let { onPlayChannel(it.id) }
                    "open_movie" -> state.favoriteMovies.firstOrNull { it.id.toString() == args["id"] }?.let(onOpenMovie)
                    "open_series" -> state.favoriteSeries.firstOrNull { it.id.toString() == args["id"] }?.let(onOpenSeries)
                    "resume" -> continues.firstOrNull { it.stableKey == args["key"] }?.let { c ->
                        when (c.kind) {
                            LauncherContinuationKind.MOVIE -> onPlayMovie(c.sourceItemId, c.positionMs)
                            LauncherContinuationKind.EPISODE -> onPlayEpisode(0L, c.targetItemId, c.positionMs)
                            LauncherContinuationKind.LIVE -> onPlayChannel(c.targetItemId)
                        }
                    }
                    "open_section" -> MainSection.entries.firstOrNull { it.name == args["section"] }?.let(onOpenSection)
                }
            },
        )
    }
    SduiView(
        root, data, false,
        modifier.fillMaxSize().padding(start = contentStart).onFocusChanged { if (it.hasFocus) onChildFocused() },
    )
}

private const val CLOCK_MS = 15_000L

private fun continueItem(c: LauncherContinuationItem): Map<String, Any?> = mapOf(
    "key" to c.stableKey,
    "title" to (c.containerTitle ?: c.title),
    "subtitle" to (c.subtitle ?: if (c.containerTitle != null) c.title else ""),
    "image" to c.posterUrl.orEmpty(),
    "progress" to if (c.durationMs > 0) (c.positionMs.toFloat() / c.durationMs).coerceIn(0f, 1f) else 0f,
    "kind" to c.kind.name,
)

private fun channelItem(c: ChannelEntity, guide: GuideSliceState, now: Long): Map<String, Any?> {
    val p = guide.programmes[c.id]?.firstOrNull { it.startMs <= now && now < it.stopMs }
    return mapOf(
        "id" to c.id.toString(), "name" to c.name, "number" to (c.number?.toString() ?: ""),
        "logo" to c.displayLogoUrl.orEmpty(), "nowTitle" to (p?.title ?: ""),
        "progress" to (p?.let { ((now - it.startMs).toFloat() / (it.stopMs - it.startMs).coerceAtLeast(1)).coerceIn(0f, 1f) } ?: 0f),
    )
}
