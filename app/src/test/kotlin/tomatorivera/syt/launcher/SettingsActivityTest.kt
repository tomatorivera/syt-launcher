package tomatorivera.syt.launcher

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import org.robolectric.Shadows.shadowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog

@RunWith(RobolectricTestRunner::class)
class SettingsActivityTest {

    @get:Rule
    val compose = createAndroidComposeRule<SettingsActivity>()

    @Test
    fun opensSettingsWithTheAppVersion() {
        compose.onNodeWithText("Configuración").assertIsDisplayed()
        compose.onNodeWithText("Versión ${BuildConfig.VERSION_NAME}").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun appStartIsLogged() {
        assertTrue(DiagnosticLog.current.readAll().contains("App started, version ${BuildConfig.VERSION_NAME}"))
    }

    @Test
    fun eachRowOpensItsScreen() {
        listOf(
            "Reglas" to RulesActivity::class.java,
            "Bloqueo manual" to ManualBlockActivity::class.java,
            "Pedido de razón" to ReasonPromptsActivity::class.java,
            "Favoritas" to FavoritesActivity::class.java,
            "Fondo" to WallpaperActivity::class.java,
            "Apps que notifican" to NotificationLevelsActivity::class.java,
            "Historial" to HistoryActivity::class.java,
            "Diagnóstico" to DiagnosticsActivity::class.java,
        ).forEach { (row, screen) ->
            // The first time, Settings may also have opened the permission wizard.
            compose.onNodeWithText(row).performScrollTo().performClick()
            compose.waitForIdle()

            assertEquals(row, screen.name, shadowOf(compose.activity).nextStartedActivity?.component?.className)
            while (shadowOf(compose.activity).nextStartedActivity != null) Unit
        }
    }
}
