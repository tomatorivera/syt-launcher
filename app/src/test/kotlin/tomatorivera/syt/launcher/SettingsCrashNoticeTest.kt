package tomatorivera.syt.launcher

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ActivityScenario
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog

@RunWith(RobolectricTestRunner::class)
class SettingsCrashNoticeTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val notice = "La app se cerró inesperadamente — ver reporte"

    @Test
    fun showsTheNoticeAfterACrash() {
        DiagnosticLog.current.recordCrash(Thread.currentThread(), RuntimeException("boom"))

        ActivityScenario.launch(SettingsActivity::class.java).use {
            compose.onNodeWithText(notice).assertIsDisplayed()
        }
    }

    @Test
    fun showsNoNoticeWithoutCrashes() {
        ActivityScenario.launch(SettingsActivity::class.java).use {
            compose.onNodeWithText(notice).assertDoesNotExist()
        }
    }

    @Test
    fun theTestBuildHasTheCrashButton() {
        ActivityScenario.launch(SettingsActivity::class.java).use {
            compose.onNodeWithText("Provocar un crash (solo prueba)").assertIsDisplayed()
        }
    }
}
