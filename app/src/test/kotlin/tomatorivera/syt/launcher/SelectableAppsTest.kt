package tomatorivera.syt.launcher

import org.junit.Assert.assertEquals
import org.junit.Test
import tomatorivera.syt.launcher.data.selectableApps
import tomatorivera.syt.launcher.rules.Target

class SelectableAppsTest {
    @Test
    fun listsAppsAlphabeticallyIgnoringCaseAndLeavesOutTheEssentialOnes() {
        val essentials = setOf(Target.App("tomatorivera.syt.launcher"), Target.App("tomatorivera.syt.launcher.dev"))
        val labels = selectableApps(TestSytApplication.FAKE_APPS, essentials).map { it.label }
        assertEquals(listOf("chrome", "Instagram", "X"), labels)
        val withoutInstagram = selectableApps(TestSytApplication.FAKE_APPS, essentials + Target.App("com.instagram.android"))
        assertEquals(listOf("chrome", "X"), withoutInstagram.map { it.label })
    }
}
