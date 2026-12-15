package tomatorivera.syt.launcher

import org.junit.Assert.assertEquals
import org.junit.Test
import tomatorivera.syt.launcher.data.selectableApps

class SelectableAppsTest {
    @Test
    fun listsAppsAlphabeticallyIgnoringCaseAndLeavesOutSytInBothBuilds() {
        val labels = selectableApps(TestSytApplication.FAKE_APPS, "tomatorivera.syt.launcher.dev").map { it.label }
        assertEquals(listOf("chrome", "Instagram", "X"), labels)
        val fromDaily = selectableApps(TestSytApplication.FAKE_APPS, "tomatorivera.syt.launcher").map { it.label }
        assertEquals(labels, fromDaily)
    }
}
