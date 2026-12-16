package tomatorivera.syt.launcher

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent

@RunWith(RobolectricTestRunner::class)
class SettingsActivityTest {

    @get:Rule
    val compose = createAndroidComposeRule<SettingsActivity>()

    @Test
    fun opensSettingsWithTheAppVersion() {
        compose.onNodeWithText("Configuración").assertIsDisplayed()
        compose.onNodeWithText("Versión ${BuildConfig.VERSION_NAME}").assertIsDisplayed()
    }

    private val verboseSwitch = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)

    @Test
    fun verboseSwitchTurnsDebugLoggingOnAndOffAndLogsTheChange() {
        val log = DiagnosticLog.current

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

    @Test
    fun appStartIsLogged() {
        assertTrue(DiagnosticLog.current.readAll().contains("App started, version ${BuildConfig.VERSION_NAME}"))
    }
}
