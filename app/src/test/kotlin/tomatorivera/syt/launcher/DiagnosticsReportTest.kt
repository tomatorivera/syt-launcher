package tomatorivera.syt.launcher

import androidx.lifecycle.ViewModelProvider
import android.net.Uri
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.core.content.FileProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.Shadows.shadowOf
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent

@RunWith(RobolectricTestRunner::class)
// Tall enough for the whole list: a lazy list only composes what fits on the screen.
@Config(qualifiers = "w400dp-h2000dp")
class DiagnosticsReportTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    // The cache folder outlives a test, so every test starts and ends without shared reports.
    @Before
    @After
    fun cleanSharedReports() {
        reportsDirectory().deleteRecursively()
        forgetFileProviderRoots()
    }

    // FileProvider remembers the cache folder of the first test in the JVM, but Robolectric gives every test
    // its own folder, so a later test would fail to find its root. Real apps keep one folder for their lifetime.
    private fun forgetFileProviderRoots() {
        val cache = FileProvider::class.java.getDeclaredField("sCache")
        cache.isAccessible = true
        (cache.get(null) as MutableMap<*, *>).clear()
    }

    private val log get() = DiagnosticLog.current
    private fun generateReport() {
        compose.onNode(hasText("Reporte") and hasClickAction()).performClick()
        compose.waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithTextCount("Copiar") > 0
        }
    }

    private fun onAllNodesWithTextCount(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().size

    private fun clipboardText(): String {
        val clipboard = ApplicationProvider.getApplicationContext<Context>().getSystemService(ClipboardManager::class.java)
        return requireNotNull(clipboard.primaryClip).getItemAt(0).text.toString()
    }

    @Test
    fun copiesAReportWithTheSectionsToTheClipboard() {
        log.info(LogComponent.App, "something happened")
        ActivityScenario.launch(DiagnosticsActivity::class.java).use {
            generateReport()
            compose.onNodeWithText("Copiar").performScrollTo().performClick()
        }

        val text = clipboardText()
        listOf("== App ==", "== Dispositivo ==", "== Permisos y servicios ==", "== Configuración ==", "== Último crash ==")
            .forEach { assertTrue(it, text.contains(it)) }
        assertTrue(text.contains(if (BuildConfig.DEBUG) "Edición: de prueba" else "Edición: diaria"))
        assertTrue(text.contains("something happened"))
        assertTrue(text.contains("ninguno"))
        assertTrue(text.contains("Apps esenciales: tomatorivera.syt.launcher, tomatorivera.syt.launcher.dev"))
    }

    @Test
    fun theReportStatesEveryPermissionAndItsState() {
        ActivityScenario.launch(DiagnosticsActivity::class.java).use {
            generateReport()
            compose.onNodeWithText("Copiar").performScrollTo().performClick()
        }

        listOf(
            "Servicio de control: Falta",
            "Exclusión de la optimización de batería: Falta",
            "Pantalla de inicio: Falta",
            "Reglas: 0 (0 activas)",
        ).forEach { assertTrue(it, clipboardText().contains(it)) }
    }

    @Test
    fun theReportHasTheLast500LinesUnlessTheFullLogIsChosen() {
        repeat(600) { log.info(LogComponent.App, "entry $it") }
        ActivityScenario.launch(DiagnosticsActivity::class.java).use {
            generateReport()
            compose.onNodeWithText("Copiar").performScrollTo().performClick()
            assertTrue(clipboardText().contains("== Log ==\nModo: últimas 500 líneas"))
            assertTrue(clipboardText().contains("entry 599\n"))
            assertFalse(clipboardText().contains("entry 0\n"))

            compose.onNodeWithTag(DIAGNOSTICS_LIST_TAG).performScrollToNode(hasTestTag(FULL_LOG_TAG))
            compose.onNodeWithTag(FULL_LOG_TAG).performClick()
            generateReport()
            compose.onNodeWithText("Copiar").performScrollTo().performClick()
        }

        assertTrue(clipboardText().contains("== Log ==\nModo: completo"))
        assertTrue(clipboardText().contains("entry 0\n"))
    }

    @Test
    fun includesTheLastCrashInFull() {
        log.recordCrash(Thread.currentThread(), IllegalStateException("kaboom"))
        ActivityScenario.launch(DiagnosticsActivity::class.java).use {
            generateReport()
            compose.onNodeWithText("Copiar").performScrollTo().performClick()
        }

        assertTrue(clipboardText().contains("java.lang.IllegalStateException: kaboom"))
    }

    @Test
    fun sharesTheReportAsATextFile() {
        ActivityScenario.launch(DiagnosticsActivity::class.java).use { scenario ->
            generateReport()
            compose.onNodeWithText("Compartir").performScrollTo().performClick()
            compose.waitUntil(timeoutMillis = 5_000) { sharedIntent(scenario) != null }

            val send = requireNotNull(sharedIntent(scenario))
            assertEquals(Intent.ACTION_SEND, send.action)
            assertEquals("text/plain", send.type)
            val uri = requireNotNull(send.getParcelableExtra(Intent.EXTRA_STREAM, android.net.Uri::class.java))
            assertEquals("content", uri.scheme)
            val file = File(
                ApplicationProvider.getApplicationContext<Context>().cacheDir,
                "reports/" + uri.lastPathSegment,
            )
            assertTrue(file.name.matches(Regex("syt-reporte-\\d{4}-\\d{2}-\\d{2}-\\d{4}\\.txt")))
            assertTrue(file.readText().contains("== App =="))
        }
    }

    @Test
    fun theHeaderSharesAReportThatIsNotGeneratedYet() {
        ActivityScenario.launch(DiagnosticsActivity::class.java).use { scenario ->
            compose.onNodeWithContentDescription("Compartir el reporte").performClick()
            compose.waitUntil(timeoutMillis = 5_000) { sharedIntent(scenario) != null }

            assertEquals("text/plain", sharedIntent(scenario)?.type)
        }
    }

    private fun sharedText(intent: Intent?): String? {
        val uri = intent?.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) ?: return null
        val app = ApplicationProvider.getApplicationContext<Context>()
        return app.contentResolver.openInputStream(uri)?.use { it.reader().readText() }
    }

    @Test
    fun theHeaderSharesANewReportAlsoWhenOneIsShown() {
        ActivityScenario.launch(DiagnosticsActivity::class.java).use { scenario ->
            generateReport()
            log.info(LogComponent.App, "written after the report")

            // The preview had the list scrolled to it.
            compose.onNodeWithTag(DIAGNOSTICS_LIST_TAG).performScrollToIndex(0)
            compose.onNodeWithContentDescription("Compartir el reporte").performClick()
            compose.waitUntil(timeoutMillis = 5_000) { sharedIntent(scenario) != null }

            assertTrue(sharedText(sharedIntent(scenario))!!.contains("written after the report"))
        }
    }

    @Test
    fun aShareAskedForWhileAReportIsGeneratedHappensWhenItIsReady() {
        ActivityScenario.launch(DiagnosticsActivity::class.java).use { scenario ->
            scenario.onActivity {
                val viewModel = ViewModelProvider(it)[ReportViewModel::class.java]
                viewModel.generateReport()
                viewModel.shareNewReport()
            }

            compose.waitUntil(timeoutMillis = 5_000) { sharedIntent(scenario) != null }
        }
    }

    private fun sharedIntent(scenario: ActivityScenario<DiagnosticsActivity>): Intent? {
        var chooser: Intent? = null
        scenario.onActivity { chooser = shadowOf(it).peekNextStartedActivity() }
        return chooser?.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
    }

    @Test
    fun generatingTheReportMarksTheCrashAsSeen() {
        log.recordCrash(Thread.currentThread(), RuntimeException("boom"))
        ActivityScenario.launch(DiagnosticsActivity::class.java).use {
            generateReport()

            assertFalse(log.hasUnseenCrash)
        }
    }

    @Test
    fun cancellingTheClearDialogChangesNothing() {
        log.info(LogComponent.App, "keep me")
        log.recordCrash(Thread.currentThread(), RuntimeException("boom"))
        ActivityScenario.launch(DiagnosticsActivity::class.java).use {
            compose.onNodeWithText("Borrar log").performClick()
            compose.onNodeWithText("¿Borrar el log?").assertIsDisplayed()
            compose.onNodeWithText("Cancelar").performClick()

            compose.onNodeWithText("¿Borrar el log?").assertDoesNotExist()
            assertTrue(log.readAll().contains("keep me"))
            assertNotNull(log.readLastCrash())
            assertTrue(log.hasUnseenCrash)
        }
    }

    @Test
    fun confirmingTheClearDialogDeletesTheLogAndTheCrashes() {
        log.info(LogComponent.App, "old problem")
        log.recordCrash(Thread.currentThread(), RuntimeException("boom"))
        ActivityScenario.launch(DiagnosticsActivity::class.java).use {
            compose.onNodeWithText("Borrar log").performClick()
            compose.onNodeWithText("Borrar").performClick()
            compose.waitUntil(timeoutMillis = 5_000) {
                shadowOf(Looper.getMainLooper()).idle()
                log.readAll().contains("Log cleared")
            }

            assertNull(log.readLastCrash())
            assertFalse(log.readAll().contains("old problem"))
            assertFalse(log.hasUnseenCrash)
        }
    }

    private fun reportsDirectory() =
        File(ApplicationProvider.getApplicationContext<Context>().cacheDir, "reports")

    @Test
    fun aShareStartedBeforeARotationIsStillDeliveredToTheNewActivity() {
        ActivityScenario.launch(DiagnosticsActivity::class.java).use { scenario ->
            generateReport()
            compose.onNodeWithText("Compartir").performScrollTo().performClick()
            scenario.recreate()
            compose.waitUntil(timeoutMillis = 5_000) { sharedIntent(scenario) != null }

            assertEquals("text/plain", sharedIntent(scenario)?.type)
        }
    }

    @Test
    fun aFailureWritingTheReportFileIsShownAndDoesNotCrash() {
        reportsDirectory().writeText("not a folder")
        ActivityScenario.launch(DiagnosticsActivity::class.java).use {
            generateReport()
            compose.onNodeWithText("Compartir").performScrollTo().performClick()
            compose.waitUntil(timeoutMillis = 5_000) { onAllNodesWithTextCount("No se pudo compartir el reporte.") > 0 }
        }

        assertTrue(log.readAll().contains("Could not write the report file"))
    }

    @Test
    fun aReportTooBigForTheClipboardPointsToShare() {
        repeat(2_000) { log.info(LogComponent.App, "a long line of log ".repeat(5) + it) }
        ActivityScenario.launch(DiagnosticsActivity::class.java).use {
            compose.onNodeWithTag(DIAGNOSTICS_LIST_TAG).performScrollToNode(hasTestTag(FULL_LOG_TAG))
            compose.onNodeWithTag(FULL_LOG_TAG).performClick()
            generateReport()
            compose.onNodeWithText("Copiar").performScrollTo().performClick()

            compose.onNodeWithText("El reporte es demasiado grande para copiarlo. Usá Compartir.").assertIsDisplayed()
        }
    }

    @Test
    fun onlyTheLatestSharedReportIsKept() {
        ActivityScenario.launch(DiagnosticsActivity::class.java).use { scenario ->
            repeat(2) {
                generateReport()
                compose.onNodeWithText("Compartir").performScrollTo().performClick()
                compose.waitUntil(timeoutMillis = 5_000) { sharedIntent(scenario) != null }
                // Taken off the queue, so the next round waits for its own share and not for this one.
                scenario.onActivity { shadowOf(it).nextStartedActivity }
            }
        }

        assertEquals(1, reportsDirectory().listFiles().orEmpty().size)
    }

    @Test
    fun clearingTheLogAlsoDeletesTheSharedReports() {
        ActivityScenario.launch(DiagnosticsActivity::class.java).use { scenario ->
            generateReport()
            compose.onNodeWithText("Compartir").performScrollTo().performClick()
            compose.waitUntil(timeoutMillis = 5_000) { sharedIntent(scenario) != null }
            assertEquals(1, reportsDirectory().listFiles().orEmpty().size)

            compose.onNodeWithText("Borrar log").performClick()
            compose.onNodeWithText("Borrar").performClick()
            compose.waitUntil(timeoutMillis = 5_000) { reportsDirectory().listFiles().orEmpty().isEmpty() }
        }
    }
}
