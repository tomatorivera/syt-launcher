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
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
// Tall enough for the whole list: a lazy list only composes what fits on the screen.
@Config(qualifiers = "w400dp-h2000dp")
class CrashButtonTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    @Test
    fun theTestBuildHasTheCrashButton() {
        ActivityScenario.launch(DiagnosticsActivity::class.java).use {
            compose.onNodeWithText("Provocar un crash (solo prueba)").performScrollTo().assertIsDisplayed()
        }
    }
}
