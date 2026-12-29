package tomatorivera.syt.launcher

import android.content.Context
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.time.Clock
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent

@RunWith(RobolectricTestRunner::class)
// Tall enough for the whole list: a lazy list only composes what fits on the screen.
@Config(qualifiers = "w400dp-h2000dp")
class VerbosePersistenceTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val verboseSwitch = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)

    @Test
    fun verboseModeComesBackAfterTheActivityAndTheLogAreCreatedAgain() {
        ActivityScenario.launch(DiagnosticsActivity::class.java).use {
            compose.onNode(verboseSwitch).performScrollTo().performClick()
            compose.onNode(verboseSwitch).assertIsOn()
        }

        // Like a new process: a fresh log reading the stored flag, and a new Activity with a new ViewModel.
        val context = ApplicationProvider.getApplicationContext<Context>()
        DiagnosticLog.install(
            DiagnosticLog(
                directory = File(context.filesDir, "log"),
                preferences = context.getSharedPreferences("diagnostics", Context.MODE_PRIVATE),
                clock = Clock.systemDefaultZone(),
                crashDirectory = File(context.filesDir, "crashes"),
                tag = BuildConfig.LOG_TAG,
            ),
        )

        ActivityScenario.launch(DiagnosticsActivity::class.java).use {
            compose.onNode(verboseSwitch).assertIsOn()
        }
    }

    @Test
    fun verboseSwitchTurnsDebugLoggingOnAndOffAndLogsTheChange() {
        val log = DiagnosticLog.current
        ActivityScenario.launch(DiagnosticsActivity::class.java).use {
            compose.onNodeWithText("Modo detallado").performScrollTo().assertIsDisplayed()
            compose.onNode(verboseSwitch).performScrollTo().assertIsOff().performClick()

            compose.onNode(verboseSwitch).assertIsOn()
            assertTrue(log.isVerbose)
            log.debug(LogComponent.Settings, "detail")
            assertTrue(log.readAll().contains("Verbose mode enabled"))
            assertTrue(log.readAll().contains("detail"))

            compose.onNode(verboseSwitch).performScrollTo().performClick()
            assertFalse(log.isVerbose)
            assertTrue(log.readAll().contains("Verbose mode disabled"))
        }
    }
}
