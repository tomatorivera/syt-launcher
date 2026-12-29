package tomatorivera.syt.launcher

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tomatorivera.syt.launcher.data.InstalledApp

private const val WAIT_MS = 10_000L

private val app get() = ApplicationProvider.getApplicationContext<TestSytApplication>()

@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class, qualifiers = "w400dp-h1600dp")
class NotificationsSectionTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val installed = MutableStateFlow<List<InstalledApp>?>(null)

    private fun waitFor(text: String) =
        compose.waitUntil(WAIT_MS) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun itSaysNothingAboutTheAppsUntilTheyAreRead() {
        val viewModel = NotificationLevelsViewModel(
            app.notificationRepository,
            installed,
            app.configChanges,
            app.packageName,
            app.notificationRetention,
            announce = {},
        )
        // Any activity of the app hosts it: the release build has no empty one.
        ActivityScenario.launch(NotificationLevelsActivity::class.java).use { scenario ->
            scenario.onActivity { it.setContent { Column { NotificationsSection(viewModel) } } }
            val none = app.getString(R.string.settings_notifications_all_normal)
            compose.waitForIdle()
            compose.onNodeWithText(none).assertDoesNotExist()

            installed.value = TestSytApplication.FAKE_APPS

            waitFor(none)
        }
    }
}
