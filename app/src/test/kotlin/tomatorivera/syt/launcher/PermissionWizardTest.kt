package tomatorivera.syt.launcher

import androidx.compose.ui.test.hasContentDescription
import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class PermissionWizardTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<TestSytApplication>()
    private val service = "Servicio de control"
    private val battery = "Exclusión de la optimización de batería"
    private val homeScreen = "Pantalla de inicio"
    private val done = "No quedan pasos. El estado de cada permiso está en Diagnóstico."

    @Before
    fun firstStart() {
        app.getSharedPreferences("permission_wizard", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun enableAccessibility() {
        Settings.Secure.putString(
            app.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ComponentName(app, ControlService::class.java).flattenToString(),
        )
    }

    private fun excludeFromBatteryOptimizations() {
        shadowOf(app.getSystemService(PowerManager::class.java)).setIgnoringBatteryOptimizations(app.packageName, true)
    }

    private fun becomeHomeScreen() = shadowOf(app.getSystemService(RoleManager::class.java)).addHeldRole(RoleManager.ROLE_HOME)

    private fun giveNotificationAccess() =
        shadowOf(app.getSystemService(NotificationManager::class.java))
            .setNotificationListenerAccessGranted(ComponentName(app, NotificationService::class.java), true)

    private fun openSettings(): Intent? {
        var intent: Intent? = null
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { intent = shadowOf(it).nextStartedActivity }
        }
        return intent
    }

    private fun wizard(test: ActivityScenario<PermissionWizardActivity>.() -> Unit) {
        ActivityScenario.launch(PermissionWizardActivity::class.java).use { it.test() }
    }

    private fun waitFor(text: String) =
        compose.waitUntil(5_000) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    private fun waitForStep(progress: String) =
        compose.waitUntil(5_000) { compose.onAllNodes(hasContentDescription(progress)).fetchSemanticsNodes().isNotEmpty() }

    private fun click(text: String) {
        compose.onNodeWithText(text).performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun ActivityScenario<PermissionWizardActivity>.startedAction(): String? {
        var intent: Intent? = null
        onActivity { intent = shadowOf(it).nextStartedActivity }
        return intent?.action
    }

    @Test
    fun comesUpOnlyTheFirstTimeSettingsOpens() {
        assertEquals(PermissionWizardActivity::class.java.name, openSettings()?.component?.className)
        assertNull(openSettings())
    }

    @Test
    fun neverComesUpForWhoAlreadyHasEverything() {
        enableAccessibility()
        excludeFromBatteryOptimizations()
        becomeHomeScreen()
        giveNotificationAccess()
        assertNull(openSettings())

        // Losing one later doesn't bring it up: the notices and Diagnostics say so.
        shadowOf(app.getSystemService(RoleManager::class.java)).removeHeldRole(RoleManager.ROLE_HOME)
        assertNull(openSettings())
    }

    @Test
    fun goesThroughEveryMissingPermissionSkippingAsAsked() {
        wizard {
            waitFor(service)
            waitForStep("Paso 1 de 5")
            click("Configuración restringida")
            assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, startedAction())
            click("Abrir ajuste")
            assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, startedAction())

            click("Saltear")
            waitFor(battery)
            waitForStep("Paso 2 de 5")
            click("Saltear")
            waitFor(homeScreen)
            click("Abrir ajuste")
            assertEquals(Settings.ACTION_HOME_SETTINGS, startedAction())
            click("Saltear")
            waitFor("Acceso a notificaciones")
            click("Abrir ajuste")
            assertEquals(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS, startedAction())
            click("Saltear")

            waitFor(done)
            click("Cerrar")
            onActivity { assertEquals(true, it.isFinishing) }
        }
    }

    @Test
    fun showsOnlyWhatIsMissingAndMovesOnOnceItIsGranted() {
        enableAccessibility()

        wizard {
            waitFor(battery)
            compose.onNodeWithText(service).assertDoesNotExist()

            moveToState(Lifecycle.State.STARTED)
            excludeFromBatteryOptimizations()
            moveToState(Lifecycle.State.RESUMED)

            waitFor(homeScreen)
        }
    }

    @Test
    fun whatWasSkippedStaysSkippedWhenTheScreenIsRecreated() {
        wizard {
            waitFor(service)
            click("Saltear")

            recreate()

            waitFor(battery)
        }
    }

    @Test
    fun diagnosticsOpensItAgain() {
        openSettings()

        ActivityScenario.launch(DiagnosticsActivity::class.java).use { scenario ->
            waitFor("Abrir el asistente de permisos")
            click("Abrir el asistente de permisos")

            var intent: Intent? = null
            scenario.onActivity { intent = shadowOf(it).nextStartedActivity }
            assertEquals(PermissionWizardActivity::class.java.name, intent?.component?.className)
        }
    }
}
