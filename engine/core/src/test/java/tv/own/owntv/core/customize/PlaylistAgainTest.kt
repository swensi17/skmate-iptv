package tv.own.owntv.core.customize

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.content.AdultCategoryClassifier
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.core.repository.identity

/** A playlist deleted and added again finds what was set up for it. */
class PlaylistAgainTest {
    private val own = SectionCustomizations(
        hiddenCategories = setOf("7:News", "70:News", "custom:1"),
        hiddenItems = mapOf("7:a" to "A"),
        categoryNames = mapOf("7:Sport" to "Mine"),
        categoryColors = mapOf("7:Sport" to "#112233"),
        adultGroups = mapOf("7:Night" to "1", "8:Day" to "0"),
        categoryOrder = listOf("7:Sport", "custom:1", "8:Day"),
    )

    @Test
    fun `everything of the playlist moves to its new number and nothing of the others`() {
        val moved = own.movedToSource(7, 12)
        assertEquals(setOf("12:News", "70:News", "custom:1"), moved.hiddenCategories)
        assertEquals(mapOf("12:a" to "A"), moved.hiddenItems)
        assertEquals("Mine", moved.categoryNames["12:Sport"])
        assertEquals("#112233", moved.categoryColors["12:Sport"])
        assertEquals(mapOf("12:Night" to "1", "8:Day" to "0"), moved.adultGroups)
        assertEquals(listOf("12:Sport", "custom:1", "8:Day"), moved.categoryOrder)
        assertEquals(own, own.movedToSource(5, 12))
    }

    @Test
    fun `the same address and login are the same playlist`() {
        val one = SourceEntity(name = "One", type = SourceType.XTREAM, url = "http://host:80/", username = "me")
        assertEquals(one.identity(), one.copy(id = 9, name = "Other", url = "http://host:80").identity())
        assertNotEquals(one.identity(), one.copy(username = "you").identity())
        assertFalse(one.identity().contains("host"))
    }

    @Test
    fun `the word of the viewer goes over the name of a group`() {
        assertTrue(own.isAdultGroup("7:Night", "Night"))
        assertTrue(AdultCategoryClassifier.isAdult("XXX", mark = null, isKidsProfile = false))
        assertFalse(AdultCategoryClassifier.isAdult("XXX", mark = false, isKidsProfile = false))
        assertTrue("not on a kids profile", AdultCategoryClassifier.isAdult("XXX", mark = false, isKidsProfile = true))
        assertTrue("7:Night" in own.withoutAdults(MediaType.LIVE).hiddenCategories)
        assertFalse(own.withoutAdults(MediaType.MOVIE).hideAdult)
    }
}
