package tomatorivera.syt.launcher

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tomatorivera.syt.launcher.ui.SytType

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestSytApplication::class)
class SytBaseTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun aLineTakesTheHeightOfTheDesignAlsoWhenItIsTheOnlyOne() {
        compose.setContent { SytTheme { Text("One line", style = SytType.Body) } }

        compose.onNodeWithText("One line").assertHeightIsEqualTo(22.dp)
    }

    /** Material's own colors are violet and pink: none of them may show through. */
    @Test
    fun everyColorOfTheThemeIsAGrayOrTheBlueOfTheDesignOrTheRedOfErrors() {
        var scheme = ""
        compose.setContent { SytTheme { scheme = MaterialTheme.colorScheme.toString() } }
        compose.waitForIdle()

        val colors = Regex("""(\w+)=Color\(([\d.]+), ([\d.]+), ([\d.]+),""").findAll(scheme).toList()
        assertTrue(scheme, colors.size > 30)
        val foreign = colors.filterNot { match ->
            val (name, red, green, blue) = match.destructured
            val r = red.toFloat()
            val g = green.toFloat()
            val b = blue.toFloat()
            val isGray = r == g && g == b
            val isBlue = b > g && g > r
            val isErrorRed = name.contains("rror") && r > g && r > b
            isGray || isBlue || isErrorRed
        }
        assertTrue(foreign.joinToString { it.value }, foreign.isEmpty())
    }
}
