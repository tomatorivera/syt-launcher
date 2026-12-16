package tomatorivera.syt.launcher

import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class BatteryOptimizationNoticeTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<SytApplication>()
    private val notice = "Android puede detener el control para ahorrar batería."

    private fun setIgnoring(ignoring: Boolean) {
        shadowOf(app.getSystemService(PowerManager::class.java)).setIgnoringBatteryOptimizations(app.packageName, ignoring)
    }

    @Test
    fun whenSytIsNotExcludedTheNoticeShowsAndItsButtonAsksAndroidForTheExclusion() {
        setIgnoring(false)
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            compose.onNodeWithText(notice).assertIsDisplayed()
            compose.onNodeWithText("Excluir de la optimización").performClick()

            var intent: Intent? = null
            scenario.onActivity { intent = shadowOf(it).nextStartedActivity }
            assertEquals(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, intent?.action)
            assertEquals("package:${app.packageName}", intent?.dataString)
        }
    }

    @Test
    fun whenSytIsExcludedTheNoticeIsNotShown() {
        setIgnoring(true)
        ActivityScenario.launch(SettingsActivity::class.java).use {
            compose.onNodeWithText(notice).assertDoesNotExist()
            compose.onNodeWithText("Excluir de la optimización").assertDoesNotExist()
        }
    }

    @Test
    fun theNoticeGoesAwayWhenComingBackAfterTheExclusion() {
        setIgnoring(false)
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            compose.onNodeWithText(notice).assertIsDisplayed()

            scenario.moveToState(Lifecycle.State.STARTED)
            setIgnoring(true)
            scenario.moveToState(Lifecycle.State.RESUMED)

            compose.onNodeWithText(notice).assertDoesNotExist()
        }
    }

    @Test
    fun theReportStatesTheBatteryOptimization() {
        setIgnoring(false)
        ActivityScenario.launch(SettingsActivity::class.java).use {
            compose.onNodeWithText("Generar reporte").performScrollTo().performClick()
            compose.waitUntil(5_000) {
                compose.onAllNodes(hasText("Optimización de batería: activa para syt", substring = true)).fetchSemanticsNodes().isNotEmpty()
            }
        }
    }
}
