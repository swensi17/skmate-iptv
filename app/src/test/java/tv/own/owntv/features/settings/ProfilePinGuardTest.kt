package tv.own.owntv.features.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.ProfileEntity

/** Which PIN a change to a profile asks for. */
class ProfilePinGuardTest {
    private val parent = ProfileEntity(id = 1, name = "Parent", avatarColor = 0, pinHash = "parent")
    private val guest = ProfileEntity(id = 2, name = "Guest", avatarColor = 0)
    private val kid = ProfileEntity(id = 3, name = "Kid", avatarColor = 0, isKids = true)
    private val all = listOf(parent, guest, kid)

    @Test
    fun `a kids profile changes nothing without a grown-up's pin`() {
        ProfileChange.entries.forEach { change ->
            assertEquals(listOf("parent"), pinsGuarding(change, kid, active = kid, all = all))
        }
    }

    @Test
    fun `with no pin anywhere everything is free, as before`() {
        assertTrue(pinsGuarding(ProfileChange.EDIT, kid, active = kid, all = listOf(guest, kid)).isEmpty())
    }

    @Test
    fun `another's locked profile is edited with its own pin`() {
        assertEquals(listOf("parent"), pinsGuarding(ProfileChange.EDIT, parent, active = guest, all = all))
    }

    @Test
    fun `the locked profile in use is edited with its pin too`() {
        assertEquals(listOf("parent"), pinsGuarding(ProfileChange.EDIT, parent, active = parent, all = all))
    }

    @Test
    fun `an unlocked profile, and a locked one being deleted, ask for nothing`() {
        assertTrue(pinsGuarding(ProfileChange.EDIT, guest, active = parent, all = all).isEmpty())
        assertTrue(pinsGuarding(ProfileChange.DELETE, parent, active = guest, all = all).isEmpty())
    }
}
