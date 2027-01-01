package tv.own.owntv.features.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.features.mobile.player.Dock
import tv.own.owntv.features.mobile.player.dockFor
import tv.own.owntv.features.mobile.player.dockPlan
import tv.own.owntv.features.shell.PlayerMode

class DockTest {
    @Test fun `a phone keeps its own arrangement however it is held`() {
        assertEquals(Dock.NONE, dockFor(360f, 740f))
        assertEquals(Dock.NONE, dockFor(412f, 915f))
        assertEquals(Dock.NONE, dockFor(915f, 412f))
    }

    @Test fun `a tablet shows the channel beside its list or over it`() {
        listOf(1280f to 800f, 960f to 600f, 1024f to 768f, 841f to 673f).forEach { (w, h) ->
            assertEquals("$w x $h", Dock.BESIDE, dockFor(w, h))
            assertEquals("$h x $w", Dock.ABOVE, dockFor(h, w))
        }
    }

    @Test fun `half of a tablet is arranged by its own size`() {
        assertEquals(Dock.ABOVE, dockFor(640f, 800f))
        assertEquals("half of a small tablet", Dock.NONE, dockFor(480f, 600f))
        assertEquals("a third", Dock.NONE, dockFor(420f, 800f))
        assertEquals("half of its height", Dock.NONE, dockFor(800f, 400f))
    }

    @Test fun `the categories get a column only where the channels keep their room`() {
        assertTrue(dockPlan(Dock.BESIDE, 1192f, 700f, 1f).columns)
        assertFalse(dockPlan(Dock.BESIDE, 872f, 500f, 1f).columns)
        assertFalse("large letters", dockPlan(Dock.BESIDE, 1192f, 700f, 1.5f).columns)
    }

    @Test fun `the picture leaves room under it and the list beside it`() {
        listOf(872f to 500f, 1192f to 700f, 600f to 480f, 1700f to 700f).forEach { (w, h) ->
            val plan = dockPlan(Dock.BESIDE, w, h, 1f)
            assertTrue("$w x $h", plan.picture * 9f / 16f <= h * 0.61f)
            assertTrue("$w x $h", plan.picture + plan.list <= w + 1f && plan.list >= 300f)
        }
        listOf(600f to 850f, 800f to 1170f, 640f to 690f).forEach { (w, h) ->
            val plan = dockPlan(Dock.ABOVE, w, h, 1f)
            assertTrue("$w x $h", plan.picture * 9f / 16f <= h * 0.45f)
            assertEquals("$w x $h", w >= 700f, plan.guide)
        }
    }

    @Test fun `with no programme to show the channels have the whole width under the picture`() {
        val plan = dockPlan(Dock.ABOVE, 800f, 1280f, 1f, hasGuide = false)
        assertEquals(800f, plan.list, 0f)
        assertFalse(plan.guide)
    }

    @Test fun `a low window leaves the guide room under the picture`() {
        listOf(872f to 430f, 760f to 470f, 600f to 480f).forEach { (w, h) ->
            val high = dockPlan(Dock.BESIDE, w, h, 1f).picture * 9f / 16f
            assertTrue("$w x $h: $high", h - high >= 209f && high >= h * 0.35f)
        }
    }

    @Test fun `the same playback stands where there is room for it`() {
        fun stand(
            mode: PlayerMode,
            live: Boolean = true,
            expanded: Boolean = false,
            docks: Boolean = true,
            inSight: Boolean = true,
        ) = standOf(mode, live, expanded, docks, inSight)
        assertEquals(Stand.NONE, stand(PlayerMode.NONE))
        assertEquals(Stand.DOCK, stand(PlayerMode.FULLSCREEN))
        assertEquals("folded", Stand.OPEN, stand(PlayerMode.FULLSCREEN, docks = false))
        assertEquals("unfolded from the strip", Stand.DOCK, stand(PlayerMode.MINI))
        assertEquals("another section", Stand.STRIP, stand(PlayerMode.FULLSCREEN, inSight = false))
        assertEquals("the whole screen", Stand.OPEN, stand(PlayerMode.FULLSCREEN, expanded = true))
        assertEquals("a film has no list to stand beside", Stand.OPEN, stand(PlayerMode.FULLSCREEN, live = false))
        assertEquals(Stand.STRIP, stand(PlayerMode.MINI, live = false))
    }
}
