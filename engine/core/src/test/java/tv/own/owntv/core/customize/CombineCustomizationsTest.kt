package tv.own.owntv.core.customize

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.epg.OwnLogo

/** Local sync puts two devices' customizations together: nothing set up on either is lost. */
class CombineCustomizationsTest {

    private val here = SectionCustomizations(
        hiddenCategories = setOf("a"),
        categoryNames = mapOf("a" to "Mine", "b" to "Here"),
        categoryOrder = listOf("a", "b"),
        customCategories = listOf(CustomCategory("1", "Sport")),
    )
    private val there = SectionCustomizations(
        hiddenCategories = setOf("c"),
        categoryNames = mapOf("b" to "There"),
        categoryOrder = listOf("c", "b"),
        customCategories = listOf(CustomCategory("1", "Sport"), CustomCategory("2", "News")),
    )

    @Test
    fun bothDevicesSettingsStay() {
        val both = combineCustomizations(here, there)
        assertEquals(setOf("a", "c"), both.hiddenCategories)
        assertEquals(listOf("1", "2"), both.customCategories.map { it.id })
        assertEquals(setOf("a", "b", "c"), both.categoryOrder.toSet())
        assertEquals("Mine", both.categoryNames["a"])
    }

    /** Whichever way a merge goes next, the names already agree. */
    @Test
    fun theDevicesEndUpAgreeing() {
        val received = combineCustomizations(here, there)
        val returned = combineCustomizations(there, received)
        assertEquals("There", received.categoryNames["b"])
        assertEquals(received.categoryNames, returned.categoryNames)
        assertEquals(received.hiddenCategories, returned.hiddenCategories)
    }

    /** A picture from the other device's storage is not here: it must not hide the logo this device shows. */
    @Test
    fun aPictureKeptElsewhereDoesNotReplaceALogo() {
        val picture = OwnLogo.saved("0123456789abcdef.png")
        val mine = SectionCustomizations(itemLogos = mapOf("a" to "http://mine/a.png", "b" to "http://mine/b.png"))
        val theirs = SectionCustomizations(itemLogos = mapOf("a" to picture, "b" to "http://their/b.png", "c" to picture))
        assertEquals(
            mapOf("a" to "http://mine/a.png", "b" to "http://their/b.png", "c" to picture),
            combineCustomizations(mine, theirs).itemLogos,
        )
    }
}
