package tv.own.owntv.features.epg

import android.app.Application
import androidx.test.platform.app.InstrumentationRegistry
import java.lang.reflect.Proxy
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.ChannelDao
import tv.own.owntv.core.database.dao.EpgDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgChannelName
import tv.own.owntv.core.epg.EpgSourceStore
import tv.own.owntv.core.epg.GuideAutoLink
import tv.own.owntv.core.epg.GuideDefaults
import tv.own.owntv.core.epg.SpareGuide
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.repository.EpgRepository
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.sync.work.EpgSyncScheduler

/** What linking channels to their guide costs at a start with nothing new in the playlist and the guide. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class LinksAtStartTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val asked = HashMap<String, Int>()
    private val channels = (1..40).map {
        ChannelEntity(sourceId = LIST, name = "Channel $it", streamUrl = "", epgChannelId = "id.$it", remoteId = "$it")
    }

    @Test
    fun `the channels and the guide's names are read once`() = runBlocking {
        val settings = SettingsRepository(context, LocaleStore.from(context))
        settings.setActiveProfile(PROFILE)
        settings.setGuideAutoMatches(setOf("$PROFILE\tkey\tid.1"))
        settings.markGuideCleared("$PROFILE", emptySet())
        val sources = EpgSourceStore(context)
        val links = GuideAutoLink(
            settings,
            dao<SourceDao> { listOf(LIST) },
            CustomizationStore(context),
            dao<ChannelDao> { if (it == "countAll") flowOf(channels.size) else channels },
            dao<EpgDao> { name ->
                if (name == "guideChannelNames") {
                    channels.map { EpgChannelName(it.epgChannelId.orEmpty(), it.name, null, null) }
                } else {
                    channels.map { it.epgChannelId.orEmpty() }
                }
            },
            neverAsked(),
            dao<ProfileDao> { emptyList<Any>() },
            sources,
            SpareGuide(context, sources, EpgSyncScheduler(context)) { GuideDefaults.read(context.assets) },
            dao<CategoryDao> { flowOf(emptyList<Any>()) },
        )
        links.run(force = false)
        asked.clear()
        links.run(force = false)
        assertEquals(1, asked["allForSources"])
        assertEquals(1, asked["guideProgrammeChannelIds"])
    }

    private inline fun <reified T> dao(crossinline answer: (String) -> Any): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
            asked.merge(method.name, 1, Int::plus)
            answer(method.name)
        } as T

    /** Nothing is linked here, so the guide file is never opened. */
    private fun neverAsked(): EpgRepository {
        val unsafe = Class.forName("sun.misc.Unsafe")
        val instance = unsafe.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
        val make = unsafe.getMethod("allocateInstance", Class::class.java)
        return make.invoke(instance, EpgRepository::class.java) as EpgRepository
    }

    private companion object {
        const val PROFILE = 1L
        const val LIST = 7L
    }
}
