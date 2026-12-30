package tomatorivera.syt.launcher

import android.content.Intent
import android.provider.Settings
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestSytApplication::class, qualifiers = "w360dp-h800dp")
class RuleEditorLayoutTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<TestSytApplication>()

    @Test
    fun aSlotWithTwelveHourTimesKeepsItsButtonsWholeOnANarrowPhone() {
        Settings.System.putString(app.contentResolver, Settings.System.TIME_12_24, "12")

        ActivityScenario.launch<RuleEditorActivity>(Intent(app, RuleEditorActivity::class.java)).use {
            compose.onNodeWithText("Quitar").performScrollTo()

            assertEquals(1, compose.onNodeWithText("Quitar", useUnmergedTree = true).lineCount())
        }
    }
}
