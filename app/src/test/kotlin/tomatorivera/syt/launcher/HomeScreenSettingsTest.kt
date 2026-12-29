package tomatorivera.syt.launcher

import android.app.role.RoleManager
import android.provider.Settings
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
class HomeScreenSettingsTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<SytApplication>()
    private val appName get() = app.getString(R.string.app_name)

    private fun assertShown(text: String) {
        compose.onNodeWithText(text).performScrollTo()
        compose.onNodeWithText(text).assertIsDisplayed()
    }

    @Test
    fun saysWhenItIsNotTheHomeScreenAndOpensTheSettingThatChoosesIt() {
        ActivityScenario.launch(SettingsActivity::class.java).use {
            assertShown("$appName no es la pantalla de inicio.")

            compose.onNodeWithText("Elegir pantalla de inicio").performScrollTo()
            compose.onNodeWithText("Elegir pantalla de inicio").performClick()
            compose.waitForIdle()

            assertEquals(Settings.ACTION_HOME_SETTINGS, shadowOf(app).nextStartedActivity?.action)
        }
    }

    @Test
    fun saysWhenItIsTheHomeScreen() {
        shadowOf(app.getSystemService(RoleManager::class.java)).addHeldRole(RoleManager.ROLE_HOME)

        ActivityScenario.launch(SettingsActivity::class.java).use {
            assertShown("$appName es la pantalla de inicio.")
        }
    }
}
