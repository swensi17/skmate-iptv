package tv.own.owntv.features.more

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import java.text.Collator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.features.shell.components.PeekRow

/** The questions beside the settings list stand as on their own page: by topic, each topic in the alphabet. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "ru")
class HelpPeekTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `each topic runs in the alphabet`() {
        var rows = emptyList<PeekRow>()
        screen.setContent { rows = helpPeek() }
        screen.waitForIdle()
        val topics = mutableListOf<MutableList<String>>()
        rows.forEach { row ->
            if (row.icon == null) topics += mutableListOf<String>() else topics.last() += row.name.orEmpty()
        }
        assertTrue("no topics", topics.size > 1)
        topics.forEach { assertEquals(it.sortedWith(Collator.getInstance()), it) }
    }
}
