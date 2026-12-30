package tomatorivera.syt.launcher

import android.content.ComponentName
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.ui.appIconTag

private const val INSTAGRAM = "com.instagram.android"

@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class LauncherIconsTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<TestSytApplication>()
    private var scenario: ActivityScenario<LauncherActivity>? = null

    @After
    fun close() {
        scenario?.close()
    }

    @Test
    fun allAppsShowTheirIconsAndOneThatCannotBeReadStillShowsItsName() {
        // Only Instagram has an icon to read; Chrome is listed but unknown to the system.
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(INSTAGRAM, "$INSTAGRAM.Main"))
        // The log says when reading Chrome's icon has failed.
        DiagnosticLog.current.isVerbose = true
        scenario = ActivityScenario.launch(LauncherActivity::class.java)
        compose.onNodeWithTag(LAUNCHER_PAGER_TAG).performTouchInput { swipeLeft() }

        compose.waitUntil(5_000) {
            compose.onAllNodes(hasTestTag(appIconTag(INSTAGRAM)), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitUntil(5_000) { DiagnosticLog.current.readAll().contains("No icon for com.android.chrome") }
        compose.waitForIdle()

        assertTrue(compose.onAllNodes(hasText("chrome")).fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodes(hasText("Tus apps")).fetchSemanticsNodes().isNotEmpty())
        assertTrue(
            compose.onAllNodes(hasTestTag(appIconTag("com.android.chrome")), useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty(),
        )
    }
}
