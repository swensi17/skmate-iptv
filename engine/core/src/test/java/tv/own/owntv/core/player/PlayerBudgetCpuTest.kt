package tv.own.owntv.core.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerBudgetCpuTest {

    private fun cpuInfo(vararg parts: String): String =
        parts.mapIndexed { i, p -> "processor\t: $i\nCPU implementer\t: 0x41\nCPU part\t: $p\n" }.joinToString("\n")

    @Test
    fun smallCoresOnly_isWeak() {
        assertTrue(PlayerBudget.onlySmallCores(cpuInfo("0xd04", "0xd04", "0xd04", "0xd04")))
    }

    @Test
    fun oneBigCore_isNotWeak() {
        assertFalse(PlayerBudget.onlySmallCores(cpuInfo("0xd03", "0xd03", "0xd09")))
    }

    @Test
    fun nothingListed_isNotWeak() {
        assertFalse(PlayerBudget.onlySmallCores("processor\t: 0\nmodel name\t: unknown\n"))
    }
}
