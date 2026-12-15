package tomatorivera.syt.launcher

import android.content.ComponentName
import android.content.Intent
import android.provider.Settings
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class ControlServiceNoticeTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<SytApplication>()
    private val offNotice = "El servicio de control está desactivado: no se bloquea nada."

    private fun setEnabledServices(value: String?) {
        Settings.Secure.putString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, value)
    }

    private val ownService get() = ComponentName(app, ControlService::class.java).flattenToString()

    @Test
    fun withTheServiceOffTheNoticeShowsAndEachButtonOpensItsAndroidSetting() {
        setEnabledServices(null)
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            compose.onNodeWithText(offNotice).assertIsDisplayed()
            compose.onNodeWithText("Configuración restringida").performClick()
            val appInfo = scenario.startedIntent()
            assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, appInfo.action)
            assertEquals("package:${app.packageName}", appInfo.dataString)

            compose.onNodeWithText("Activar el servicio").performClick()
            assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, scenario.startedIntent().action)
        }
    }

    @Test
    fun withTheServiceOnTheNoticeIsNotShown() {
        setEnabledServices("com.other/.Service:$ownService")
        ActivityScenario.launch(SettingsActivity::class.java).use {
            compose.onNodeWithText(offNotice).assertDoesNotExist()
            compose.onNodeWithText("Activar el servicio").assertDoesNotExist()
        }
    }

    @Test
    fun theNoticeGoesAwayWhenComingBackAfterEnablingTheService() {
        setEnabledServices(null)
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            compose.onNodeWithText(offNotice).assertIsDisplayed()

            scenario.moveToState(Lifecycle.State.STARTED)
            setEnabledServices(ownService)
            scenario.moveToState(Lifecycle.State.RESUMED)

            compose.onNodeWithText(offNotice).assertDoesNotExist()
        }
    }

    @Test
    fun theReportStatesWhetherTheServiceIsActive() {
        setEnabledServices(ownService)
        ActivityScenario.launch(SettingsActivity::class.java).use {
            compose.onNodeWithText("Generar reporte").performScrollTo().performClick()
            compose.waitUntil(5_000) { reportShows("Servicio de control: activo") }
            assertTrue(reportShows("Reglas: 0 (0 activas)"))
            assertFalse(reportShows("desactivado"))
        }
    }

    private fun reportShows(text: String) =
        compose.onAllNodes(androidx.compose.ui.test.hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    private fun ActivityScenario<SettingsActivity>.startedIntent(): Intent {
        var intent: Intent? = null
        onActivity { intent = shadowOf(it).nextStartedActivity }
        return checkNotNull(intent) { "no activity was started" }
    }
}
