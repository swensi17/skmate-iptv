package tv.own.owntv.core.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SettingsFilesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val zoom = intPreferencesKey("zoom")
    private val name = stringPreferencesKey("name")
    private val file get() = File(folder.root, "owntv_settings.preferences_pb")
    private val written get() = File(folder.root, "owntv_settings.preferences_pb.tmp")

    /** What DataStore itself writes, with a text longer than one length byte holds. */
    private fun save() = opened { store ->
        store.edit {
            it[zoom] = 95
            it[name] = "имя".repeat(100)
        }
    }

    private fun <T> opened(use: suspend (androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences>) -> T): T =
        runBlocking {
            val job = Job()
            try {
                use(PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { file })
            } finally {
                job.cancelAndJoin()
            }
        }

    @Test
    fun `settings killed between the removal and the rename are back`() {
        save()
        assertTrue(file.renameTo(written))

        assertEquals(1, SettingsFiles.recover(folder.root))

        assertEquals(95, opened { it.data.first()[zoom] })
        assertFalse(written.exists())
    }

    @Test
    fun `a file in its place is not touched`() {
        save()
        val before = file.readBytes()
        written.writeBytes(byteArrayOf(0x0A, 0x01, 0x00))

        assertEquals(0, SettingsFiles.recover(folder.root))

        assertArrayEquals(before, file.readBytes())
    }

    @Test
    fun `a file cut short while being written is not taken`() {
        save()
        val whole = file.readBytes()
        assertTrue(file.delete())
        for (length in listOf(0, 1, 2, whole.size / 2, whole.size - 1)) {
            written.writeBytes(whole.copyOf(length))
            assertEquals("$length of ${whole.size}", 0, SettingsFiles.recover(folder.root))
        }
        assertFalse(file.exists())
    }

    @Test
    fun `no folder yet is nothing to do`() {
        assertEquals(0, SettingsFiles.recover(File(folder.root, "none")))
    }
}
