package tv.own.owntv.features.kino

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.kino.ClipLink
import tv.own.owntv.core.kino.KinoItem
import tv.own.owntv.ui.components.ReelSide
import tv.own.owntv.ui.components.ReelSides

/** The clips on both sides of the one being played; null: it stands alone. */
@Composable
internal fun rememberSides(reel: KinoReel, vm: KinoViewModel): ReelSides? {
    val isAuto by vm.playsNext.collectAsStateWithLifecycle(true)
    val sides = reel.sides
    return remember(sides, isAuto) {
        val waits = when (sides.link) {
            ClipLink.EPISODE -> R.string.player_next_episode
            ClipLink.PART -> R.string.kino_next_part
            else -> R.string.kino_next_clip
        }
        fun side(item: KinoItem?) = item?.let { ReelSide(it.name, it.poster, waits) { vm.turn(reel, it) } }
        if (sides.prev == null && sides.next == null) null else ReelSides(side(sides.prev), side(sides.next), isAuto)
    }
}
