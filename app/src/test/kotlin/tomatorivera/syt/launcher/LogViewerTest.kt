package tomatorivera.syt.launcher

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent

@RunWith(RobolectricTestRunner::class)
// Tall enough for the whole list: a lazy list only composes what fits on the screen.
@Config(application = TestSytApplication::class, qualifiers = "w400dp-h3000dp")
class LogViewerTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val log get() = DiagnosticLog.current

    private fun nodes(text: String) = compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes()

    private fun waitFor(text: String) = compose.waitUntil(5_000) { nodes(text).isNotEmpty() }

    private fun waitForNo(text: String) = compose.waitUntil(5_000) { nodes(text).isEmpty() }

    private fun click(text: String) {
        compose.onNodeWithTag(DIAGNOSTICS_LIST_TAG).performScrollToNode(hasText(text))
        compose.onNodeWithText(text).performClick()
    }

    private fun viewer(test: () -> Unit) {
        ActivityScenario.launch(DiagnosticsActivity::class.java).use { test() }
    }

    private fun logThree() {
        log.error(LogComponent.Database, "disk failed", IllegalStateException("kaboom"))
        log.warn(LogComponent.Alarms, "inexact alarm")
        log.error(LogComponent.Alarms, "alarm lost")
    }

    @Test
    fun filtersByLevelByComponentAndByBoth() {
        logThree()

        viewer {
            waitFor("inexact alarm")

            click("ERROR")
            waitForNo("inexact alarm")
            waitFor("disk failed")
            waitFor("alarm lost")
            compose.onNodeWithText("ERROR").assertIsSelected()

            click("Alarms")
            waitForNo("disk failed")
            waitFor("alarm lost")

            click("Todos los niveles")
            waitFor("inexact alarm")
            waitForNo("disk failed")

            click("Todos los componentes")
            waitFor("disk failed")

            click("DEBUG")
            waitFor("No hay entradas.")
        }
    }

    @Test
    fun theStackTraceShowsOnTappingItsEntry() {
        logThree()

        viewer {
            waitFor("disk failed")
            waitForNo("java.lang.IllegalStateException: kaboom")

            click("disk failed")

            waitFor("java.lang.IllegalStateException: kaboom")
        }
    }
}
