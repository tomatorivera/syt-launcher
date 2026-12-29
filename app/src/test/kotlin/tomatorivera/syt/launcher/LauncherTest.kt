package tomatorivera.syt.launcher

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.provider.Settings
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.time.Instant
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import tomatorivera.syt.launcher.data.InstalledApp
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog

/** The clock of [TestSytApplication] is fixed at 10:00 on 2026-12-15, in UTC. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class LauncherTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<TestSytApplication>()
    private var scenario: ActivityScenario<LauncherActivity>? = null

    @After
    fun close() {
        scenario?.close()
    }

    private fun use24HourFormat(value: String) = Settings.System.putString(app.contentResolver, Settings.System.TIME_12_24, value)

    @Before
    fun use24Hours() {
        use24HourFormat("24")
    }

    private fun open() {
        scenario = ActivityScenario.launch(LauncherActivity::class.java)
    }

    private fun swipeToAllApps() {
        compose.onNodeWithTag(LAUNCHER_PAGER_TAG).performTouchInput { swipeLeft() }
        compose.waitForIdle()
    }

    private fun waitForText(text: String) =
        compose.waitUntil(5_000) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    private fun waitForNoText(text: String) =
        compose.waitUntil(5_000) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isEmpty() }

    private fun top(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().positionInRoot.y

    private fun broadcast(action: String, packageName: String) {
        app.sendBroadcast(Intent(action, Uri.fromParts("package", packageName, null)))
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun theTimeUntilTheFirstFrameIsLoggedInVerboseMode() {
        DiagnosticLog.current.isVerbose = true
        open()
        compose.waitForIdle()

        compose.waitUntil(5_000) { DiagnosticLog.current.readAll().contains("ms (created)") }
    }

    @Test
    fun theHomeIntentResolvesToTheLauncher() {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)

        val activities = app.packageManager.queryIntentActivities(home, 0).map { it.activityInfo.name }

        assertEquals(listOf(LauncherActivity::class.java.name), activities)
    }

    @Test
    fun theHomePageShowsTheTime() {
        open()

        waitForText("10:00")
    }

    @Test
    fun theTimeFollowsThePhones12HourSetting() {
        use24HourFormat("12")
        app.clock.set(Instant.parse("2026-12-15T22:00:00Z"))
        open()

        compose.waitUntil(5_000) { compose.onAllNodes(hasText("10:00", substring = true)).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun theTimeFollowsTheMinuteTick() {
        open()
        waitForText("10:00")

        app.clock.set(Instant.parse("2026-12-15T10:01:00Z"))
        app.sendBroadcast(Intent(Intent.ACTION_TIME_TICK))
        shadowOf(Looper.getMainLooper()).idle()

        waitForText("10:01")
    }

    @Test
    fun allAppsAreInAlphabeticalOrderIgnoringCaseAndAccentsWithoutSytItself() {
        app.apps = TestSytApplication.FAKE_APPS + InstalledApp("com.example.abaco", "Ábaco", "com.example.abaco.Main")
        open()
        swipeToAllApps()
        waitForText("Ábaco")

        // The other build of syt is just another app: only the running one is left out.
        val own = TestSytApplication.FAKE_APPS.first { it.packageName == app.packageName }.label
        val names = listOf("Ábaco", "chrome", "Instagram", "syt", "syt dev", "X") - own
        assertEquals(names, names.sortedBy(::top))
        compose.onNodeWithText(own).assertDoesNotExist()
    }

    @Test
    fun installingAndUninstallingAnAppUpdatesTheOpenList() {
        open()
        swipeToAllApps()
        waitForText("Instagram")

        app.apps = TestSytApplication.FAKE_APPS + InstalledApp("com.example.maps", "Maps", "com.example.maps.Main")
        broadcast(Intent.ACTION_PACKAGE_ADDED, "com.example.maps")
        waitForText("Maps")

        app.apps = TestSytApplication.FAKE_APPS
        broadcast(Intent.ACTION_PACKAGE_REMOVED, "com.example.maps")
        waitForNoText("Maps")
    }

    @Test
    fun tappingAnAppOpensIt() {
        open()
        swipeToAllApps()
        waitForText("Instagram")

        compose.onNodeWithText("Instagram").performClick()

        val started = shadowOf(app).nextStartedActivity
        assertEquals(ComponentName("com.instagram.android", "com.instagram.android.Main"), started?.component)
        assertTrue(started.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    @Test
    fun longPressingTheTimeOpensSettings() {
        open()
        waitForText("10:00")

        compose.onNodeWithText("10:00").performTouchInput { longClick() }
        compose.waitForIdle()

        val started = shadowOf(app).nextStartedActivity
        assertEquals(SettingsActivity::class.java.name, started?.component?.className)
        // Not in the launcher's task, which the home button clears.
        assertTrue(started.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    @Test
    fun theHomeButtonGoesBackToTheHomePage() {
        open()
        swipeToAllApps()
        waitForText("Instagram")

        scenario?.onActivity { activity ->
            InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(activity, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
        }
        compose.waitForIdle()

        compose.onNodeWithText("10:00").assertIsDisplayed()
        compose.onNodeWithText("Instagram").assertDoesNotExist()
    }

    @Test
    fun backGoesFromAllAppsToTheHomePageAndNeverCloses() {
        open()
        swipeToAllApps()
        waitForText("Instagram")

        repeat(2) {
            scenario?.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.waitForIdle()
        }

        compose.onNodeWithText("10:00").assertIsDisplayed()
        scenario?.onActivity { assertTrue(!it.isFinishing) }
    }
}
