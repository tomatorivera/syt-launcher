package tomatorivera.syt.launcher

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tomatorivera.syt.launcher.data.WallpaperStore

@RunWith(RobolectricTestRunner::class)
// Real drawing, to look at the pixels of the launcher's background.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestSytApplication::class)
class WallpaperTest {
    @get:Rule
    val renderer = SystemPropertyRule("robolectric.pixelCopyRenderMode", "hardware")

    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<TestSytApplication>()

    private fun storedAgain() = WallpaperStore(app.getSharedPreferences("wallpaper", 0)).wallpaper.value

    private fun setSliderTo(percent: Float) {
        compose.onNodeWithContentDescription("Velo oscuro")
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) { it(percent) }
        compose.waitForIdle()
    }

    /** The color of a corner of the launcher, where there is no text. What the window leaves to the system is transparent. */
    private fun launcherBackground(): Int {
        ActivityScenario.launch(LauncherActivity::class.java).use {
            compose.waitForIdle()
            val drawn = compose.onRoot().captureToImage().asAndroidBitmap()
            return drawn.getPixel(drawn.width - 1, drawn.height - 1)
        }
    }

    @Test
    fun theVeilStartsAtHalfOverTheSystemWallpaper() {
        val color = launcherBackground()

        assertEquals(128f, Color.alpha(color).toFloat(), 1f)
        assertEquals(0, Color.red(color))
    }

    @Test
    fun theVeilChosenInSettingsIsKeptAndDarkensTheLauncher() {
        ActivityScenario.launch(SettingsActivity::class.java).use {
            setSliderTo(20f)
            compose.onNodeWithText("Velo oscuro: 20 %").assertExists()
        }

        assertEquals(20, storedAgain().veil)
        assertEquals(51f, Color.alpha(launcherBackground()).toFloat(), 1f)
    }

    @Test
    fun theVeilGoesUpToNinetyPercent() {
        app.wallpaperStore.setVeil(100)

        assertEquals(90, storedAgain().veil)
    }
}

class SystemPropertyRule(private val name: String, private val value: String) : ExternalResource() {
    private var previous: String? = null

    override fun before() {
        previous = System.setProperty(name, value)
    }

    override fun after() {
        previous?.let { System.setProperty(name, it) } ?: System.clearProperty(name)
    }
}
