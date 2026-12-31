package tv.own.owntv.core.epg

import java.io.File
import java.lang.reflect.Proxy
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.dao.ChannelDao
import tv.own.owntv.core.database.dao.EpgDao
import tv.own.owntv.core.database.entity.ChannelEntity

class MissedNamesTest {
    private fun <T> unasked(type: Class<T>): T =
        type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, _, _ -> error("not asked") })

    private val matcher = EpgAutoMatcher(unasked(ChannelDao::class.java), GuideCandidates(unasked(EpgDao::class.java)))
    private val guide = listOf(GuideCandidate("discovery", "Discovery Channel", hasProgrammes = true, names = setOf("discovery channel")))

    private fun channel(name: String) = ChannelEntity(sourceId = 1, name = name, streamUrl = "", remoteId = name)

    private fun match(names: List<String>, missed: MutableSet<Long>?) = runBlocking {
        matcher.match(SectionCustomizations(), names.map(::channel), guide, true, EpgMatcher.AUTO_THRESHOLD, missed)
    }

    @Test
    fun `a name without a guide is compared once`() {
        val missed = HashSet<Long>()
        match(listOf("Kitchen", "Kitchen", "Discovery Channel HD"), missed)
        assertEquals(setOf(MissedNames.key("Kitchen")), missed)
        // Known as missed, even the right name is not looked at: that is how it shows nothing was compared.
        val known = hashSetOf(MissedNames.key("Discovery Channel HD"))
        assertTrue(match(listOf("Discovery Channel HD"), known).applied.isEmpty())
        assertEquals(1, match(listOf("Discovery Channel HD"), HashSet()).applied.size)
    }

    @Test
    fun `the links are the same with and without the memory`() {
        val names = listOf("Kitchen", "Discovery Channel", "Discovery Channel HD", "Travel 24")
        val missed = HashSet<Long>()
        val first = match(names, missed).applied
        assertEquals(match(names, null).applied, first)
        assertEquals(first, match(names, missed).applied)
    }

    @Test
    fun `other guides start it over`() {
        val file = File.createTempFile("missed", null)
        try {
            val names = MissedNames(file)
            names.keep(7, setOf(1L, 2L))
            assertEquals(setOf(1L, 2L), names.of(7))
            assertEquals(emptySet<Long>(), names.of(8))
            file.writeBytes(byteArrayOf(0, 0))
            assertEquals("half a file is no file", emptySet<Long>(), names.of(7))
        } finally {
            file.delete()
        }
    }
}
