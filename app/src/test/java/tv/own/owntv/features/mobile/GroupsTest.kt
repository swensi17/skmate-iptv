package tv.own.owntv.features.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.customize.CustomCategory
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.entity.CategoryEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.mobile.live.groupRows
import tv.own.owntv.features.mobile.live.instead

class GroupsTest {
    private fun group(id: Long, name: String, source: Long = 1) =
        CategoryEntity(id = id, sourceId = source, mediaType = MediaType.LIVE, name = name, remoteId = null)

    private val groups = listOf(group(1, "News"), group(2, "Sport"), group(3, "Kids"))

    @Test fun `a hidden group stays on the page in its own place`() {
        val own = SectionCustomizations(
            hiddenCategories = setOf("1:Sport"),
            categoryOrder = listOf("1:Kids"),
            categoryNames = mapOf("1:News" to "My news"),
        )
        val rows = groupRows(groups, own, withOwn = false, kids = false, names = emptyMap())
        assertEquals(listOf("Kids", "My news", "Sport"), rows.map { it.name })
        assertEquals(listOf(true, true, false), rows.map { it.shown })
    }

    @Test fun `what is hidden lasts through a refresh that numbers the groups anew`() {
        val own = SectionCustomizations(hiddenCategories = setOf(CustomizeKeys.category(groups[1])))
        val anew = groups.map { it.copy(id = it.id + 500) }
        val rows = groupRows(anew, own, withOwn = false, kids = false, names = emptyMap())
        assertEquals(listOf("Sport"), rows.filterNot { it.shown }.map { it.name })
    }

    @Test fun `the viewer's own groups belong to no playlist`() {
        val own = SectionCustomizations(customCategories = listOf(CustomCategory("custom:1", "Mine")))
        assertEquals(4, groupRows(groups, own, withOwn = true, kids = false, names = emptyMap()).size)
        assertEquals(3, groupRows(groups, own, withOwn = false, kids = false, names = emptyMap()).size)
    }

    @Test fun `two playlists with one name keep a switch each`() {
        val both = listOf(group(1, "News"), group(9, "News", source = 2))
        val rows = groupRows(
            both, SectionCustomizations(), withOwn = false, kids = false, names = mapOf(1L to "A", 2L to "B"),
        )
        assertEquals(listOf("A", "B"), rows.map { it.playlist })
        assertEquals(2, rows.map { it.key }.toSet().size)
    }

    @Test fun `from a group that is gone the way leads to all channels`() {
        val rail = listOf(LiveRailItem(LiveKey.Favorites), LiveRailItem(LiveKey.All), LiveRailItem(LiveKey.Folder(1)))
        assertEquals(LiveKey.All, instead(rail, LiveKey.Folder(2)))
        assertNull(instead(rail, LiveKey.Folder(1)))
        assertNull("a list of the app's own", instead(rail, LiveKey.History))
        val withoutAll = rail.filter { it.key != LiveKey.All }
        assertEquals("all channels hidden too", LiveKey.Favorites, instead(withoutAll, LiveKey.Folder(2)))
        assertNull("nothing read yet", instead(emptyList(), LiveKey.Folder(2)))
    }
}
