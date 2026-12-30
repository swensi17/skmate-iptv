package tv.own.owntv.core.metadata

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AheadOfPageTest {
    @Test
    fun `a lookup made ahead is known as one on every thread, the page's own is not`() = runBlocking {
        assertFalse(AheadOfPage.isOn())
        withContext(AheadOfPage) {
            assertTrue(AheadOfPage.isOn())
            withContext(Dispatchers.IO) { assertTrue(AheadOfPage.isOn()) }
        }
        assertFalse(AheadOfPage.isOn())
    }

    @Test
    fun `a page asks at once, a poster after a rest`() {
        assertTrue(MetadataRepository.restMs(page = true) < MetadataRepository.restMs(page = false))
        assertTrue(MetadataRepository.restMs(page = false) < MetadataRepository.FOCUS_DEBOUNCE_MS)
    }
}
