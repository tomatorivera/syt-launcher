package tomatorivera.syt.launcher

import android.content.ComponentName
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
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
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.rules.NotificationLevel
import tomatorivera.syt.launcher.rules.Target

@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class LauncherNoticesTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<TestSytApplication>()
    private var scenario: ActivityScenario<LauncherActivity>? = null

    // The title over the report: the button that generates it says the same.
    private val reportTitle = hasText("Reporte") and !hasClickAction()
    private val crashNotice = "La app se cerró sola. Ver reporte"
    private val serviceNotice = "Bloqueo apagado. Activar el servicio"
    private val batteryNotice = "Control en riesgo. Revisar batería"

    @Before
    fun everythingInOrder() {
        enableService(true)
        excludeFromBatteryOptimizations(true)
    }

    @After
    fun close() {
        scenario?.close()
    }

    private fun enableService(enabled: Boolean) {
        val service = ComponentName(app, ControlService::class.java).flattenToString()
        Settings.Secure.putString(
            app.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            if (enabled) service else null,
        )
    }

    private fun excludeFromBatteryOptimizations(excluded: Boolean) {
        shadowOf(app.getSystemService(PowerManager::class.java)).setIgnoringBatteryOptimizations(app.packageName, excluded)
    }

    private fun open() {
        scenario = ActivityScenario.launch(LauncherActivity::class.java)
    }

    private fun waitForText(text: String) =
        compose.waitUntil(5_000) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    private fun startedIntent(): Intent {
        var intent: Intent? = null
        scenario?.onActivity { intent = shadowOf(it).nextStartedActivity }
        return checkNotNull(intent) { "no activity was started" }
    }

    private fun comeBack() {
        scenario?.moveToState(Lifecycle.State.CREATED)
        scenario?.moveToState(Lifecycle.State.RESUMED)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w360dp-h640dp")
    fun everyNoticeFitsInOneLineOnANarrowPhone() {
        enableService(false)
        excludeFromBatteryOptimizations(false)
        DiagnosticLog.current.recordCrash(Thread.currentThread(), RuntimeException("boom"))
        // The notification access only matters while some app's notifications may be taken off the panel.
        runBlocking { app.notificationRepository.setLevel(Target.App("com.instagram.android"), NotificationLevel.Filtered) }
        open()
        val notices = listOf(crashNotice, serviceNotice, batteryNotice, "Filtrado apagado. Dar acceso")
        notices.forEach(::waitForText)

        val wrapped = notices.filter { compose.onNodeWithText(it, useUnmergedTree = true).lineCount() > 1 }

        assertEquals(emptyList<String>(), wrapped)
    }

    @Test
    fun withNothingToAttendToThereAreNoNotices() {
        open()
        compose.waitForIdle()

        listOf(crashNotice, serviceNotice, batteryNotice).forEach { compose.onNodeWithText(it).assertDoesNotExist() }
    }

    @Test
    fun withTheServiceOffTheNoticeOpensAccessibilityAndGoesAwayOnceSolved() {
        enableService(false)
        open()
        waitForText(serviceNotice)

        compose.onNodeWithText(serviceNotice).performClick()
        assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, startedIntent().action)

        enableService(true)
        comeBack()
        compose.waitUntil(5_000) { compose.onAllNodes(hasText(serviceNotice)).fetchSemanticsNodes().isEmpty() }
    }

    @Test
    fun aPhoneWithoutTheSettingsScreenSaysSo() {
        enableService(false)
        open()
        waitForText(serviceNotice)
        shadowOf(app).checkActivities(true)

        compose.onNodeWithText(serviceNotice).performClick()

        assertEquals("No se pudo abrir esa pantalla de Android.", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun theBatteryNoticeAsksForTheExclusion() {
        excludeFromBatteryOptimizations(false)
        open()
        waitForText(batteryNotice)

        compose.onNodeWithText(batteryNotice).performClick()

        val intent = startedIntent()
        assertEquals(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, intent.action)
        assertEquals("package:${app.packageName}", intent.dataString)
    }

    @Test
    fun afterACrashTheNoticeLeadsToTheReport() {
        DiagnosticLog.current.recordCrash(Thread.currentThread(), RuntimeException("boom"))
        open()
        waitForText(crashNotice)

        compose.onNodeWithText(crashNotice).performClick()
        val intent = startedIntent()
        assertEquals(DiagnosticsActivity::class.java.name, intent.component?.className)

        ActivityScenario.launch<DiagnosticsActivity>(intent).use {
            compose.waitUntil(5_000) { compose.onAllNodes(reportTitle).fetchSemanticsNodes().isNotEmpty() }
            compose.onNode(reportTitle).assertIsDisplayed()
            assertTrue(compose.onAllNodes(hasText("java.lang.RuntimeException: boom", substring = true))
                .fetchSemanticsNodes().isNotEmpty())
        }
    }

    @Test
    fun theCrashNoticeOfSettingsAlsoLeadsToTheReport() {
        DiagnosticLog.current.recordCrash(Thread.currentThread(), RuntimeException("boom"))
        ActivityScenario.launch(SettingsActivity::class.java).use { settings ->
            compose.onNodeWithText(app.getString(R.string.settings_crash_notice)).performClick()

            var intent: Intent? = null
            settings.onActivity { intent = shadowOf(it).nextStartedActivity }
            assertEquals(DiagnosticsActivity::class.java.name, intent?.component?.className)
            assertTrue(intent?.getBooleanExtra(DiagnosticsActivity.EXTRA_SHOW_REPORT, false) == true)
        }
    }

    @Test
    fun diagnosticsAlreadyOpenAlsoShowsTheReport() {
        ActivityScenario.launch(DiagnosticsActivity::class.java).use { diagnostics ->
            val intent = Intent(app, DiagnosticsActivity::class.java).putExtra(DiagnosticsActivity.EXTRA_SHOW_REPORT, true)
            diagnostics.onActivity { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it, intent) }

            compose.waitUntil(5_000) { compose.onAllNodes(reportTitle).fetchSemanticsNodes().isNotEmpty() }
        }
    }
}
