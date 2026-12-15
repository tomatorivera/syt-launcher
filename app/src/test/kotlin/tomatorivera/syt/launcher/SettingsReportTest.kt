package tomatorivera.syt.launcher

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent

@RunWith(RobolectricTestRunner::class)
class SettingsReportTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val log get() = DiagnosticLog.current
    private val notice = "La app se cerró inesperadamente — ver reporte"

    private fun generateReport() {
        compose.onNodeWithText("Generar reporte").performScrollTo().performClick()
        compose.waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithTextCount("Copiar") > 0
        }
    }

    private fun onAllNodesWithTextCount(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().size

    private fun clipboardText(): String {
        val clipboard = ApplicationProvider.getApplicationContext<Context>().getSystemService(ClipboardManager::class.java)
        return clipboard.primaryClip!!.getItemAt(0).text.toString()
    }

    @Test
    fun copiesAReportWithTheSectionsToTheClipboard() {
        log.info(LogComponent.App, "something happened")
        ActivityScenario.launch(SettingsActivity::class.java).use {
            generateReport()
            compose.onNodeWithText("Copiar").performScrollTo().performClick()
        }

        val text = clipboardText()
        listOf("== App ==", "== Dispositivo ==", "== Permisos y servicios ==", "== Configuración ==", "== Último crash ==")
            .forEach { assertTrue(it, text.contains(it)) }
        assertTrue(text.contains("Edición: de prueba"))
        assertTrue(text.contains("something happened"))
        assertTrue(text.contains("ninguno"))
    }

    @Test
    fun theReportHasTheLast500LinesUnlessTheFullLogIsChosen() {
        repeat(600) { log.info(LogComponent.App, "entry $it") }
        ActivityScenario.launch(SettingsActivity::class.java).use {
            generateReport()
            compose.onNodeWithText("Copiar").performScrollTo().performClick()
            assertTrue(clipboardText().contains("== Log (últimas 500 líneas) =="))
            assertTrue(clipboardText().contains("entry 599\n"))
            assertFalse(clipboardText().contains("entry 0\n"))

            compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox)).performScrollTo().performClick()
            generateReport()
            compose.onNodeWithText("Copiar").performScrollTo().performClick()
        }

        assertTrue(clipboardText().contains("== Log (completo) =="))
        assertTrue(clipboardText().contains("entry 0\n"))
    }

    @Test
    fun includesTheLastCrashInFull() {
        log.recordCrash(Thread.currentThread(), IllegalStateException("kaboom"))
        ActivityScenario.launch(SettingsActivity::class.java).use {
            generateReport()
            compose.onNodeWithText("Copiar").performScrollTo().performClick()
        }

        assertTrue(clipboardText().contains("java.lang.IllegalStateException: kaboom"))
    }

    @Test
    fun sharesTheReportAsATextFile() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            generateReport()
            compose.onNodeWithText("Compartir").performScrollTo().performClick()
            compose.waitUntil(timeoutMillis = 5_000) { sharedIntent(scenario) != null }

            val send = sharedIntent(scenario)!!
            assertEquals(Intent.ACTION_SEND, send.action)
            assertEquals("text/plain", send.type)
            val uri = send.getParcelableExtra(Intent.EXTRA_STREAM, android.net.Uri::class.java)!!
            assertEquals("content", uri.scheme)
            val file = File(
                ApplicationProvider.getApplicationContext<Context>().cacheDir,
                "reports/" + uri.lastPathSegment,
            )
            assertTrue(file.name.matches(Regex("syt-reporte-\\d{4}-\\d{2}-\\d{2}-\\d{4}\\.txt")))
            assertTrue(file.readText().contains("== App =="))
        }
    }

    private fun sharedIntent(scenario: ActivityScenario<SettingsActivity>): Intent? {
        var chooser: Intent? = null
        scenario.onActivity { chooser = shadowOf(it).peekNextStartedActivity() }
        return chooser?.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
    }

    @Test
    fun theCrashNoticeGoesAwayAfterGeneratingTheReportAndTappingItGeneratesIt() {
        log.recordCrash(Thread.currentThread(), RuntimeException("boom"))
        ActivityScenario.launch(SettingsActivity::class.java).use {
            compose.onNodeWithText(notice).assertIsDisplayed().performClick()
            compose.waitUntil(timeoutMillis = 5_000) { onAllNodesWithTextCount("Copiar") > 0 }

            compose.onNodeWithText(notice).assertDoesNotExist()
            assertFalse(log.hasUnseenCrash)
        }
    }

    @Test
    fun cancellingTheClearDialogChangesNothing() {
        log.info(LogComponent.App, "keep me")
        log.recordCrash(Thread.currentThread(), RuntimeException("boom"))
        ActivityScenario.launch(SettingsActivity::class.java).use {
            compose.onNodeWithText("Borrar log").performScrollTo().performClick()
            compose.onNodeWithText("¿Borrar el log?").assertIsDisplayed()
            compose.onNodeWithText("Cancelar").performClick()

            compose.onNodeWithText("¿Borrar el log?").assertDoesNotExist()
            assertTrue(log.readAll().contains("keep me"))
            assertNotNull(log.readLastCrash())
            compose.onNodeWithText(notice).assertIsDisplayed()
        }
    }

    @Test
    fun confirmingTheClearDialogDeletesTheLogAndTheCrashes() {
        log.info(LogComponent.App, "old problem")
        log.recordCrash(Thread.currentThread(), RuntimeException("boom"))
        ActivityScenario.launch(SettingsActivity::class.java).use {
            compose.onNodeWithText("Borrar log").performScrollTo().performClick()
            compose.onNodeWithText("Borrar").performClick()
            compose.waitUntil(timeoutMillis = 5_000) { !log.hasUnseenCrash }
            compose.waitForIdle()

            assertNull(log.readLastCrash())
            assertFalse(log.readAll().contains("old problem"))
            assertTrue(log.readAll().contains("Log cleared"))
            compose.onNodeWithText(notice).assertDoesNotExist()
        }
    }
}
