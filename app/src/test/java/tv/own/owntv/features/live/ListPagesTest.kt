package tv.own.owntv.features.live

import org.junit.Assert.assertTrue
import org.junit.Test

class ListPagesTest {

    /** Rows taken in a second by a held page key: a screen of thirteen, twenty times. */
    private val heldPageKey = 13 * 20

    @Test
    fun aHeldPageKeyHasAThirdOfASecondOfRowsInHand() {
        assertTrue(ListPages.prefetchDistance * 1000 / heldPageKey >= 333)
    }

    @Test
    fun theFirstPageStaysSmall() = assertTrue(ListPages.initialLoadSize <= 60)

    @Test
    fun aHundredRowsCostOneRead() = assertTrue(ListPages.pageSize >= 100)

    @Test
    fun thePagesAroundTheScreenAreNotDropped() {
        assertTrue(ListPages.maxSize >= ListPages.pageSize + 2 * ListPages.prefetchDistance)
    }
}
