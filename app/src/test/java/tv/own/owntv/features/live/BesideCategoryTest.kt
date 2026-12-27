package tv.own.owntv.features.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.live.LiveKey

class BesideCategoryTest {
    private val keys = listOf(LiveKey.All, LiveKey.Folder(1), LiveKey.Folder(2), LiveKey.Folder(3))
    private val rail = keys.map { LiveRailItem(it) }

    @Test
    fun `the next category takes the place of a hidden one`() {
        assertEquals(LiveKey.Folder(2), rail.beside(LiveKey.Folder(1)))
    }

    @Test
    fun `the last one gives way to the one before`() {
        assertEquals(LiveKey.Folder(2), rail.beside(LiveKey.Folder(3)))
    }

    @Test
    fun `a category that is not there has nothing beside it`() = assertNull(rail.beside(LiveKey.Folder(9)))
}
