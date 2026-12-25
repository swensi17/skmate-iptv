package tv.own.owntv.core.update

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UpdateFileTest {
    @get:Rule val folder = TemporaryFolder()

    private val sum = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"

    @Test
    fun `the published file is taken`() {
        assertTrue(isPublishedFile(folder.newFile().apply { writeText("abc") }, sum))
    }

    /** One byte in the middle: as long as the good one and with a good head, so the system would offer it. */
    @Test
    fun `a file spoilt on the way is refused`() {
        assertFalse(isPublishedFile(folder.newFile().apply { writeText("aXc") }, sum))
        assertFalse(isPublishedFile(folder.newFile().apply { writeText("ab") }, sum))
    }

    @Test
    fun `without a sum the installer decides`() {
        assertTrue(isPublishedFile(folder.newFile().apply { writeText("aXc") }, null))
    }

    @Test
    fun `the sum is read from the release`() {
        assertEquals(sum, ReleaseList.sumOf(JSONObject("""{"digest":"sha256:$sum"}""")))
        assertEquals(null, ReleaseList.sumOf(JSONObject("""{"digest":null}""")))
    }
}
