package tomatorivera.syt.launcher

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CrashButtonTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    @Test
    fun theTestBuildHasTheCrashButton() {
        ActivityScenario.launch(SettingsActivity::class.java).use {
            compose.onNodeWithText("Provocar un crash (solo prueba)").performScrollTo().assertIsDisplayed()
        }
    }
}
