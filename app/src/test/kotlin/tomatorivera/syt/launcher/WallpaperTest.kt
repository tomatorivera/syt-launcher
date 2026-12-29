package tomatorivera.syt.launcher

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.ExifInterface
import android.net.Uri
import android.provider.MediaStore
import android.util.Size
import android.view.WindowManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tomatorivera.syt.launcher.data.WallpaperStore
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog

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

    private val copy = File(app.filesDir, "wallpaper.jpg")

    private fun newStore() = WallpaperStore(copy, app.getSharedPreferences("wallpaper", 0), app.contentResolver, DiagnosticLog.current)

    private fun storedAgain() = newStore().wallpaper.value

    /** A JPEG of one color, stored as [width] x [height] and marked to be shown turned as [orientation] says. */
    private fun picture(
        width: Int,
        height: Int,
        color: Int = Color.RED,
        orientation: Int = ExifInterface.ORIENTATION_NORMAL,
    ): Uri {
        val file = File(app.cacheDir, "picture-$width-$height-$orientation.jpg")
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 100, it) }
        ExifInterface(file.path).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
            saveAttributes()
        }
        return Uri.fromFile(file)
    }

    private fun screen(): Pair<Int, Int> {
        val bounds = app.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
        return bounds.width() to bounds.height()
    }

    private fun copySize(): Pair<Int, Int> {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(copy.path, options)
        return options.outWidth to options.outHeight
    }

    private fun waitFor(text: String) =
        compose.waitUntil(5_000) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    /** Opens the photo picker from Settings and answers it with [image], or cancels it. */
    private fun ActivityScenario<SettingsActivity>.pick(image: Uri?) {
        compose.onNodeWithText("Elegir imagen").performScrollTo().performClick()
        compose.waitForIdle()
        onActivity { activity ->
            val shadow = shadowOf(activity)
            val request = shadow.nextStartedActivityForResult.intent
            assertEquals(MediaStore.ACTION_PICK_IMAGES, request.action)
            val result = if (image == null) Activity.RESULT_CANCELED else Activity.RESULT_OK
            shadow.receiveResult(request, result, image?.let { Intent().setData(it) })
        }
        compose.waitForIdle()
    }

    /** Waits for the launcher to have the image, which is read in the background. */
    private fun waitForImage() = awaitUntil("the wallpaper image to be read") { app.wallpaperStore.wallpaper.value.image != null }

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
        app.wallpaperStore.showVeil(100)
        app.wallpaperStore.saveVeil()

        assertEquals(90, storedAgain().veil)
    }

    @Test
    fun choosingAnImageKeepsAReducedCopyThatTheLauncherShows() {
        val (width, height) = screen()
        ActivityScenario.launch(SettingsActivity::class.java).use { settings ->
            settings.pick(picture(width * 4, height * 4))
            waitFor("Imagen propia.")
        }

        assertEquals(width to height, copySize())
        // Red, darkened by half.
        val color = launcherBackground()
        assertEquals(255, Color.alpha(color))
        assertEquals(127f, Color.red(color).toFloat(), 3f)
        assertEquals(0f, Color.green(color).toFloat(), 3f)
    }

    @Test
    fun aMuchWiderImageIsCutToTheScreen() {
        val (width, height) = screen()
        runBlocking { app.wallpaperStore.choose(picture(width * 8, height * 2), Size(width, height)) }

        assertEquals(width to height, copySize())
    }

    @Test
    fun anImageChosenWithThePhoneOnItsSideIsStillCutForItUpright() {
        runBlocking { app.wallpaperStore.choose(picture(1280, 1920), Size(480, 320)) }

        assertEquals(320 to 480, copySize())
    }

    @Test
    fun aTransparentImageIsShownOverBlackAsItWillBeAfterARestart() {
        val file = File(app.cacheDir, "transparent.png")
        val transparent = Bitmap.createBitmap(40, 80, Bitmap.Config.ARGB_8888)
        file.outputStream().use { transparent.compress(Bitmap.CompressFormat.PNG, 100, it) }

        runBlocking { app.wallpaperStore.choose(Uri.fromFile(file), Size(320, 480)) }

        val shown = requireNotNull(app.wallpaperStore.wallpaper.value.image).copy(Bitmap.Config.ARGB_8888, false)
        assertEquals(Color.BLACK, shown.getPixel(20, 40))
    }

    @Test
    fun theVeilFollowsTheDragAndIsSavedOnRelease() {
        ActivityScenario.launch(SettingsActivity::class.java).use {
            val slider = compose.onNodeWithContentDescription("Velo oscuro").performScrollTo()
            slider.performTouchInput {
                down(centerLeft)
                // Past the end: the first pixels of a drag don't move the slider.
                moveTo(centerRight + Offset(width.toFloat(), 0f))
            }
            compose.waitForIdle()

            assertEquals(90, app.wallpaperStore.wallpaper.value.veil)
            assertEquals(50, storedAgain().veil)

            slider.performTouchInput { up() }
            compose.waitForIdle()

            assertEquals(90, storedAgain().veil)
        }
    }

    @Test
    fun theImageIsTurnedAsItsOrientationSays() {
        // Stored lying down, shown standing up: 40 x 20 is a 20 x 40 picture, too small to be reduced.
        val turned = picture(40, 20, orientation = ExifInterface.ORIENTATION_ROTATE_90)

        runBlocking { app.wallpaperStore.choose(turned, Size(320, 480)) }

        assertEquals(20 to 40, copySize())
    }

    @Test
    fun theChosenImageIsStillThereAfterARestart() {
        runBlocking { app.wallpaperStore.choose(picture(40, 80), Size(320, 480)) }

        val restarted = newStore()

        awaitUntil("the stored image to be read") { restarted.wallpaper.value.image != null }
    }

    @Test
    fun goingBackToTheSystemWallpaperDeletesTheCopy() {
        runBlocking { app.wallpaperStore.choose(picture(40, 80), Size(320, 480)) }
        ActivityScenario.launch(SettingsActivity::class.java).use {
            compose.onNodeWithText("Usar el fondo del sistema").performScrollTo().performClick()
            waitFor("Fondo del sistema.")
        }

        assertFalse(copy.exists())
        assertNull(app.wallpaperStore.wallpaper.value.image)
    }

    @Test
    fun cancellingThePickerChangesNothing() {
        ActivityScenario.launch(SettingsActivity::class.java).use { settings ->
            settings.pick(null)

            compose.onNodeWithText("Fondo del sistema.").assertExists()
        }
        assertFalse(copy.exists())
    }

    @Test
    fun anImageThatCannotBeReadKeepsThePreviousOneAndIsLogged() {
        val broken = File(app.cacheDir, "broken.jpg").apply { writeText("not an image") }
        runBlocking { app.wallpaperStore.choose(picture(40, 80), Size(320, 480)) }
        val before = copy.readBytes()
        ActivityScenario.launch(SettingsActivity::class.java).use { settings ->
            settings.pick(Uri.fromFile(broken))
            waitFor("No se pudo usar esa imagen. Queda el fondo anterior.")
            compose.onNodeWithText("Imagen propia.").assertExists()
        }

        assertArrayEquals(before, copy.readBytes())
        assertTrue(DiagnosticLog.current.readAllLines().any { "Could not read the chosen image" in it })
    }

    @Test
    fun aStoredImageThatCannotBeReadLeavesTheSystemWallpaperAndIsLogged() {
        copy.writeText("not an image")

        val store = newStore()

        awaitUntil("the failure to be logged") {
            DiagnosticLog.current.readAllLines().any { "Could not read the wallpaper image" in it }
        }
        assertNull(store.wallpaper.value.image)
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
