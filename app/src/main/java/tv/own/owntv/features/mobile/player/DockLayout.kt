@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.mobile.player

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt

/** Where a wide window keeps a place for the channel beside its list: nowhere, at the end side or on top. */
internal enum class Dock { NONE, BESIDE, ABOVE }

private const val NARROWEST_DP = 600f
private const val LOWEST_DP = 480f
private const val TWO_COLUMNS_DP = 600f
private const val GUIDE_BESIDE_DP = 700f
private const val WIDEST_TYPE = 1.5f
private const val RATIO = 16f / 9f

/** By the window alone, never by the device: half of a tablet is a phone, an unfolded phone is a tablet. */
internal fun dockFor(widthDp: Float, heightDp: Float): Dock = when {
    widthDp < NARROWEST_DP || heightDp < LOWEST_DP -> Dock.NONE
    widthDp > heightDp -> Dock.BESIDE
    else -> Dock.ABOVE
}

/** Sizes in dp inside a section [width] by [height]. [columns]: the categories stand beside the channels. */
internal data class DockPlan(val picture: Float, val list: Float, val columns: Boolean, val guide: Boolean)

private const val SMALL_SHARE = 0.42f
private const val EVEN_SHARE = 0.5f
private const val LIST_SHARE = 0.52f
private const val HIGHEST_SHARE = 0.44f
private const val HIGHEST_BESIDE = 0.6f

internal fun dockPlan(dock: Dock, width: Float, height: Float, fontScale: Float): DockPlan {
    val type = fontScale.coerceIn(1f, WIDEST_TYPE)
    return when (dock) {
        Dock.NONE -> DockPlan(0f, width, columns = false, guide = false)
        Dock.BESIDE -> {
            val columns = width * (1f - SMALL_SHARE) >= TWO_COLUMNS_DP * type
            val side = width * if (columns) SMALL_SHARE else EVEN_SHARE
            DockPlan(minOf(side, height * HIGHEST_BESIDE * RATIO), width - side, columns, guide = true)
        }
        Dock.ABOVE -> {
            val guide = width >= GUIDE_BESIDE_DP * type
            DockPlan(minOf(width, height * HIGHEST_SHARE * RATIO), if (guide) width * LIST_SHARE else width, columns = false, guide = guide)
        }
    }
}

/**
 * A section with the channel beside its list. The list is one and the same in every arrangement, so turning the
 * tablet or resizing the window keeps its place. [columns] is what a section without a dock was told.
 */
@Composable
internal fun DockLayout(
    dock: Dock,
    columns: Boolean,
    picture: @Composable () -> Unit,
    title: @Composable () -> Unit,
    guide: @Composable () -> Unit,
    list: @Composable (columns: Boolean) -> Unit,
) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val plan = dockPlan(dock, maxWidth.value, maxHeight.value, LocalDensity.current.fontScale)
    val docks = dock != Dock.NONE
    Layout(
        contents = listOf(
            { list(if (docks) plan.columns else columns) },
            { if (docks) picture() },
            { if (docks) title() },
            { if (docks && plan.guide) guide() },
        ),
        modifier = Modifier.fillMaxSize(),
    ) { (lists, pictures, titles, guides), room ->
        val w = room.maxWidth
        val h = room.maxHeight
        val listWidth = if (docks) (plan.list * density).roundToInt().coerceIn(0, w) else w
        val beside = dock == Dock.BESIDE
        val side = if (beside) w - listWidth else w
        val pictureWidth = (plan.picture * density).roundToInt().coerceIn(0, side)
        val pictureHeight = (pictureWidth / RATIO).roundToInt().coerceAtMost(h)
        val seen = pictures.map { it.measure(Constraints.fixed(pictureWidth, pictureHeight)) }
        val named = titles.map { it.measure(Constraints(minWidth = side, maxWidth = side, maxHeight = h - pictureHeight)) }
        val under = pictureHeight + (named.maxOfOrNull { it.height } ?: 0)
        val rest = (h - under).coerceAtLeast(0)
        val listTop = if (docks && !beside) under else 0
        val listed = lists.map { it.measure(Constraints.fixed(listWidth, h - listTop)) }
        val told = guides.map { it.measure(Constraints.fixed(w - listWidth, rest)) }
        layout(w, h) {
            val from = if (beside) listWidth else 0
            listed.forEach { it.placeRelative(0, listTop) }
            seen.forEach { it.placeRelative(from + (side - pictureWidth) / 2, 0) }
            named.forEach { it.placeRelative(from, pictureHeight) }
            told.forEach { it.placeRelative(listWidth, under) }
        }
    }
}

/** Whether a tablet shows its channel beside the list. Off, it opens over the list, as on a phone. */
internal object DockPrefs {
    private const val FILE = "tablet_view"
    private const val KEY = "beside"
    private var prefs: SharedPreferences? = null
    var on by mutableStateOf(true)
        private set

    fun init(context: Context) {
        if (prefs != null) return
        val file = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).also { prefs = it }
        on = file.getBoolean(KEY, true)
    }

    fun set(value: Boolean) {
        on = value
        prefs?.edit()?.putBoolean(KEY, value)?.apply()
    }
}
