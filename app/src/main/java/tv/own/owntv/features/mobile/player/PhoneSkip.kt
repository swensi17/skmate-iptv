@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import kotlinx.coroutines.flow.combine
import tv.own.owntv.R
import tv.own.owntv.core.kino.SkipMode
import tv.own.owntv.features.mobile.kit.MobileChoiceSheet
import tv.own.owntv.features.mobile.kit.MobileRow
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.kit.felt
import tv.own.owntv.player.LocalFilmSkips
import tv.own.owntv.player.NextOffer
import tv.own.owntv.player.PlaybackEngine
import tv.own.owntv.player.SkipFill
import tv.own.owntv.player.SkipsHere
import tv.own.owntv.player.label
import tv.own.owntv.ui.components.OwnTVIcon

/**
 * Where the keys over a picture stand: in its lower right corner, over the [bar] of the player and never under it. In a
 * roomy picture that place is the same whether the bar is there or not, so a key does not run from the finger. In the
 * [isTight] picture of an upright phone they sink to the edge with the bar away; with it they are lower themselves, and
 * the buttons in the middle give way by [lift].
 */
internal class KeyPlace(height: Dp, bar: Dp, isUp: Boolean) {
    private val isTight = height < Roomy
    private val isPressed = isTight && isUp
    val bottom: Dp = if (isPressed) bar + 4.dp else if (isTight) 12.dp else bar + 12.dp
    val size: Dp = if (isPressed) 36.dp else 48.dp
    val lift: Dp = if (isPressed) size / 2 else 0.dp
}

/** Leaves the ad or the intro, or lets it play. */
@Composable
internal fun PhoneSkip(place: KeyPlace, canShow: Boolean, modifier: Modifier = Modifier) {
    val skips = LocalFilmSkips.current ?: return
    SkipsHere(skips, canShow)
    val part = skips.offer.takeIf { canShow } ?: return
    val whole = stringResource(part.kind.label)
    PhoneKeys(place, modifier) { shape ->
        PhoneKey(
            stringResource(R.string.skip_now), shape.semantics { contentDescription = whole }, skips::leave,
        ) { SkipFill(skips, Color.White.copy(alpha = LIGHT), Modifier.matchParentSize()) }
        PhoneKey(stringResource(R.string.content_key_watch), shape, skips::keep) {}
    }
}

/** Starts the next episode now, or lets this one play to its end. */
@Composable
internal fun PhoneNext(next: PhoneNextOffer, place: KeyPlace, modifier: Modifier = Modifier) {
    if (!next.stands) return
    PhoneKeys(place, modifier) { shape ->
        PhoneKey(stringResource(R.string.player_next_episode, next.seconds), shape.weight(1f, fill = false), next::start) {}
        PhoneKey(stringResource(R.string.common_cancel), shape, next::cancel) {}
    }
}

/** What [PhoneNext] stands for, by the same clock as the card on a TV. */
@Stable
internal class PhoneNextOffer(private val engine: PlaybackEngine) {
    var stands by mutableStateOf(false)
        private set
    var seconds by mutableIntStateOf(0)
        private set
    private var isPutAway by mutableStateOf(false)

    fun start() {
        cancelled()
        engine.next()
    }

    fun cancel() {
        cancelled()
        engine.cancelAutoNext()
    }

    private fun cancelled() {
        isPutAway = true
        stands = false
    }

    /** Another episode is the next one: what was said about the one before does not count. */
    fun renew() {
        isPutAway = false
    }

    fun look(msLeft: Long, hasNext: Boolean) {
        stands = hasNext && !isPutAway && NextOffer.isDue(msLeft)
        seconds = NextOffer.seconds(msLeft)
    }
}

@Composable
internal fun rememberPhoneNext(engine: PlaybackEngine, isLive: Boolean): PhoneNextOffer {
    val offer = remember(engine) { PhoneNextOffer(engine) }
    val next by engine.nextUpMeta.collectAsStateWithLifecycle()
    val nav by engine.nav.collectAsStateWithLifecycle()
    // The sleep timer's "end of the episode" stops there: nothing is next.
    val isLast by engine.stopsAtItemEnd.collectAsStateWithLifecycle()
    val isOver = isLive || isLast
    val has = nav.hasNext && next != null && !isOver
    LaunchedEffect(offer, next, nav.hasNext) { offer.renew() }
    LaunchedEffect(offer, has) {
        combine(engine.duration, engine.position, NextOffer::msLeft).collect { offer.look(it, has) }
    }
    return offer
}

@Composable
private fun PhoneKeys(place: KeyPlace, modifier: Modifier, keys: @Composable RowScope.(Modifier) -> Unit) = Box(modifier.fillMaxSize()) {
    Row(
        Modifier.align(AbsoluteAlignment.BottomRight).absolutePadding(left = 14.dp, right = 14.dp, bottom = place.bottom),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) { keys(Modifier.height(place.size).clip(RoundedCornerShape(4.dp)).background(Dark)) }
}

@Composable
private fun PhoneKey(text: String, modifier: Modifier, onPress: () -> Unit, fill: @Composable BoxScope.() -> Unit) =
    Box(modifier.widthIn(min = 48.dp).clickable(role = Role.Button, onClick = felt(action = onPress)), Alignment.Center) {
        fill()
        Text(
            text, Modifier.padding(horizontal = 16.dp), style = MobileType.Button,
            color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }

/** The row of a sheet that leads to the choice; only for what has marks. */
@Composable
internal fun SkipRow(onOpen: () -> Unit) {
    val skips = LocalFilmSkips.current ?: return
    if (skips.marks == null) return
    MobileRow(
        stringResource(R.string.skip_tile), onOpen, line = stringResource(skips.mode.label), icon = OwnTVIcon.SKIP_NEXT,
    )
}

/** The setting itself, chosen over the film. */
@Composable
internal fun SkipSheet(onDismiss: () -> Unit) {
    val skips = LocalFilmSkips.current ?: return
    MobileChoiceSheet(
        stringResource(R.string.skip_title), SkipMode.entries.map { it to stringResource(it.label) }, skips.mode,
        skips.choose, onDismiss,
    )
}

/** The player's bar before it was measured. */
internal val UsualBar = 50.dp

private val Roomy = 280.dp
private const val PANEL = 0xE6181A1D
private val Dark = Color(PANEL)
private const val LIGHT = 0.16f
