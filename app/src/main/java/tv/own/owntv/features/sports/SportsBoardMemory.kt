package tv.own.owntv.features.sports

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import tv.own.owntv.core.sports.BoardSort
import tv.own.owntv.core.sports.GuideSport
import tv.own.owntv.ui.stage.keptGrid

/** The board's filters and place, outside the screen: under a full-screen channel the board is not there at all. */
internal class SportsBoardMemory {
    var query by mutableStateOf("")
    var sports by mutableStateOf(emptySet<GuideSport>())
    var countries by mutableStateOf(emptySet<String>())
    var sort by mutableStateOf(BoardSort.RELEVANCE)
    val cards = keptGrid()
    val grid: LazyGridState get() = cards.state

    /** The card whose channel was opened, until focus is back on it. */
    var opened: String? = null
}
