@file:Suppress("MaxLineLength")

package tv.own.owntv.features.mobile

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.customize.CustomCategory
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.entity.CategoryEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.mobile.kit.contrast
import tv.own.owntv.features.mobile.kit.inkOn
import tv.own.owntv.features.mobile.kit.readableOn
import tv.own.owntv.features.mobile.live.TagColor
import tv.own.owntv.features.mobile.live.TagLook
import tv.own.owntv.features.mobile.live.groupRows
import tv.own.owntv.features.mobile.live.instead
import tv.own.owntv.features.mobile.live.isMoved
import tv.own.owntv.features.mobile.live.placeBack
import tv.own.owntv.features.mobile.live.stepped
import tv.own.owntv.features.mobile.live.tagColor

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

    private val rail = listOf(LiveRailItem(LiveKey.Favorites), LiveRailItem(LiveKey.All)) +
        listOf("Moldova", "Russia", "Sport").mapIndexed { at, name -> LiveRailItem(LiveKey.Folder(at + 1L), name) }

    private fun without(id: Long) = rail.filter { it.key != LiveKey.Folder(id) }

    @Test fun `in place of a hidden group comes the next one, after the last the one over it`() {
        assertEquals(LiveKey.Folder(2), instead(rail, without(1), LiveKey.Folder(1)))
        assertEquals(LiveKey.Folder(2), instead(rail, without(3), LiveKey.Folder(3)))
        val noFavourites = rail.filter { it.key != LiveKey.Favorites }
        assertEquals("a tag of the app's own", LiveKey.All, instead(rail, noFavourites, LiveKey.Favorites))
    }

    @Test fun `nothing is chosen for a group that is there or was never seen`() {
        assertNull(instead(rail, rail, LiveKey.Folder(1)))
        assertNull(instead(rail, without(1), LiveKey.Folder(99)))
        assertNull("nothing read yet", instead(rail, emptyList(), LiveKey.Folder(2)))
    }

    @Test fun `after a refresh the group is found by its name`() {
        val anew = rail.take(2) + LiveRailItem(LiveKey.Folder(501), "Moldova") + LiveRailItem(LiveKey.Folder(502), "Russia")
        assertEquals(LiveKey.Folder(502), instead(rail, anew, LiveKey.Folder(2)))
        assertEquals("gone from the playlist", LiveKey.Folder(502), instead(rail, anew, LiveKey.Folder(3)))
    }

    @Test fun `a group steps over one that is made of two`() {
        val blocks = listOf(listOf("a"), listOf("b1", "b2"), listOf("c"))
        assertEquals(listOf("a", "c", "b1", "b2"), blocks.stepped(up = true) { it == "c" })
        assertEquals(listOf("b1", "b2", "a", "c"), blocks.stepped(up = false) { it == "a" })
        assertNull(blocks.stepped(up = true) { it == "a" })
        assertNull(blocks.stepped(up = false) { it == "c" })
    }

    @Test fun `a group put back stands where the playlist has it`() {
        val natural = listOf("a", "b", "c", "d")
        assertEquals(listOf("d", "a", "b", "c"), placeBack(listOf("d", "c", "a", "b"), natural, setOf("c")))
        assertEquals("the only one that was moved", emptyList<String>(), placeBack(listOf("b", "a", "c", "d"), natural, setOf("b")))
        assertEquals("never moved", listOf("d"), placeBack(listOf("d"), natural, setOf("a")))
        assertTrue(isMoved(listOf("b", "a", "c", "d"), natural, setOf("b")))
        assertFalse(isMoved(natural, natural, setOf("b")))
    }

    @Test fun `a hidden tag of the app is out, all of the section always stays`() {
        val look = TagLook(hidden = setOf(LiveKey.Favorites, LiveKey.All), order = listOf(LiveKey.All, LiveKey.History, LiveKey.Favorites))
        assertEquals(listOf(LiveKey.All, LiveKey.Folder(1)), look.arrange(rail).map { it.key }.take(2))
        val moved = TagLook().moved(LiveKey.All, up = true, seen = listOf(LiveKey.Favorites, LiveKey.History, LiveKey.All))
        assertEquals("over the one in sight", listOf(LiveKey.Favorites, LiveKey.All, LiveKey.History, LiveKey.Catchup), moved.order)
    }

    @Test fun `words on a tag are read on any of its colours`() {
        TagColor.entries.forEach { color ->
            val ground = checkNotNull(tagColor(color.hex))
            assertTrue(color.name, contrast(inkOn(ground), ground) >= 4.5f)
            assertTrue(color.name, contrast(readableOn(ground, Color.White), ground) >= 4.5f)
        }
        assertNull(tagColor("red"))
        assertNull(tagColor("#12345"))
    }
}
