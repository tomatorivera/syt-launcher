package tomatorivera.syt.launcher

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SettingsActivityTest {

    @get:Rule
    val compose = createAndroidComposeRule<SettingsActivity>()

    @Test
    fun opensSettingsWithTheAppVersion() {
        compose.onNodeWithText("Configuración").assertIsDisplayed()
        compose.onNodeWithText("Versión ${BuildConfig.VERSION_NAME}").assertIsDisplayed()
    }
}
