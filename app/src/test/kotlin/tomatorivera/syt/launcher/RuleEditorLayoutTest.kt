package tomatorivera.syt.launcher

import android.content.Intent
import android.provider.Settings
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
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
            fun top(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().positionInRoot.y

            // The default slot, whose hours take the most room, on one line and with its button to remove it whole.
            assertEquals(top("10:00 PM"), top("11:59 PM"))
            compose.onNodeWithContentDescription("Quitar").performScrollTo().assertIsDisplayed().assertWidthIsAtLeast(40.dp)
        }
    }
}
