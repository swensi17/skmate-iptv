package tv.own.owntv.features.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ProblemReportTest {
    @Test fun urlIsCutToHost() {
        val out = ProblemReport.redact("open http://user:pw@panel.example.com:8080/live/u/p/1.ts?token=abc failed")
        assertEquals("open http://panel.example.com:8080 failed", out)
    }

    @Test fun secretsAreErased() {
        val out = ProblemReport.redact("password=hunter2 user: bob mac=00:1A:79:AA key=\"zzz\"")
        assertFalse(out.contains("hunter2"))
        assertFalse(out.contains("bob"))
        assertFalse(out.contains("00:1A"))
        assertFalse(out.contains("zzz"))
    }

    @Test fun plainTextStays() {
        assertEquals("[2026] ERROR · exo · live", ProblemReport.redact("[2026] ERROR · exo · live"))
    }
}
