package tomatorivera.syt.launcher

import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import java.time.DayOfWeek
import java.time.LocalTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import tomatorivera.syt.launcher.rules.BlockDuringRule
import tomatorivera.syt.launcher.rules.Rule as BlockRule
import tomatorivera.syt.launcher.rules.ScheduledSlot
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.TimeSlot

/** The permissions and current blocks of Diagnóstico. The test clock is at Tuesday 2026-12-15 10:00. */
@RunWith(RobolectricTestRunner::class)
// Tall enough for the whole list: a lazy list only composes what fits on the screen.
@Config(application = TestSytApplication::class, qualifiers = "w400dp-h2000dp")
class DiagnosticsTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<TestSytApplication>()

    private fun enableAccessibility(enabled: Boolean) {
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

    private fun becomeHomeScreen() = shadowOf(app.getSystemService(RoleManager::class.java)).addHeldRole(RoleManager.ROLE_HOME)

    private fun giveNotificationAccess() =
        shadowOf(app.getSystemService(NotificationManager::class.java))
            .setNotificationListenerAccessGranted(ComponentName(app, NotificationService::class.java), true)

    private fun inEntry(permission: SystemPermission, text: String) =
        hasText(text) and hasAnyAncestor(hasTestTag(permissionTag(permission)))

    private fun waitForState(permission: SystemPermission, state: String) =
        compose.waitUntil(5_000) { compose.onAllNodes(inEntry(permission, state)).fetchSemanticsNodes().isNotEmpty() }

    /** An active permission shows a check, which says so to accessibility services. */
    private fun waitForActive(permission: SystemPermission) {
        val active = hasContentDescription("Activo") and hasAnyAncestor(hasTestTag(permissionTag(permission)))
        compose.waitUntil(5_000) { compose.onAllNodes(active, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun waitFor(text: String) =
        compose.waitUntil(5_000) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    private fun ActivityScenario<DiagnosticsActivity>.clickAndGetIntent(permission: SystemPermission, button: String): Intent {
        compose.onNode(inEntry(permission, button)).performClick()
        var intent: Intent? = null
        onActivity { intent = shadowOf(it).nextStartedActivity }
        return checkNotNull(intent) { "no activity was started" }
    }

    private fun diagnostics(test: ActivityScenario<DiagnosticsActivity>.() -> Unit) {
        ActivityScenario.launch(DiagnosticsActivity::class.java).use { it.test() }
    }

    @Test
    fun withNothingGrantedEveryPermissionIsMissingAndItsButtonsOpenItsSettings() {
        diagnostics {
            SystemPermission.entries.forEach { waitForState(it, "Falta") }

            val appInfo = clickAndGetIntent(SystemPermission.Accessibility, "Configuración restringida")
            assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, appInfo.action)
            assertEquals("package:${app.packageName}", appInfo.dataString)
            assertEquals(
                Settings.ACTION_ACCESSIBILITY_SETTINGS,
                clickAndGetIntent(SystemPermission.Accessibility, "Activar").action,
            )
            val battery = clickAndGetIntent(SystemPermission.Battery, "Activar")
            assertEquals(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, battery.action)
            assertEquals("package:${app.packageName}", battery.dataString)
            assertEquals(Settings.ACTION_HOME_SETTINGS, clickAndGetIntent(SystemPermission.HomeScreen, "Activar").action)
            compose.onNode(inEntry(SystemPermission.Notifications, "Activar")).performScrollTo()
            assertEquals(
                Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS,
                clickAndGetIntent(SystemPermission.Notifications, "Activar").action,
            )
        }
    }

    @Test
    fun accessibilityEnabledWithoutAConnectedServiceIsNotActive() {
        enableAccessibility(true)

        diagnostics {
            waitForState(SystemPermission.Accessibility, "Otorgado, sin conectar")
            compose.onNode(inEntry(SystemPermission.Accessibility, "Configuración restringida")).assertDoesNotExist()
        }
    }

    @Test
    fun grantedPermissionsAreActiveOnceTheServiceConnects() {
        enableAccessibility(true)
        excludeFromBatteryOptimizations(true)
        becomeHomeScreen()
        giveNotificationAccess()
        val service = Robolectric.setupService(ControlService::class.java)
        service.onServiceConnected()
        Robolectric.setupService(NotificationService::class.java).onListenerConnected()

        diagnostics {
            SystemPermission.entries.forEach { waitForActive(it) }
            // Android has no dialog to take the exclusion back, only the list.
            assertEquals(
                Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS,
                clickAndGetIntent(SystemPermission.Battery, "Exclusión de la optimización de batería").action,
            )
        }
    }

    @Test
    fun onlyAPermissionThatIsNotActiveSaysWhatItIsFor() {
        excludeFromBatteryOptimizations(true)

        diagnostics {
            waitForActive(SystemPermission.Battery)

            compose.onNode(inEntry(SystemPermission.Battery, app.getString(SystemPermission.Battery.purpose)))
                .assertDoesNotExist()
            compose.onNode(inEntry(SystemPermission.HomeScreen, app.getString(SystemPermission.HomeScreen.purpose)))
                .assertExists()
        }
    }

    @Test
    fun theStatesAreReadAgainOnComingBack() {
        diagnostics {
            waitForState(SystemPermission.HomeScreen, "Falta")

            moveToState(Lifecycle.State.STARTED)
            becomeHomeScreen()
            moveToState(Lifecycle.State.RESUMED)

            waitForActive(SystemPermission.HomeScreen)
        }
    }

    private fun blockRule(name: String, fromHour: Int, toHour: Int, target: Target) = BlockDuringRule(
        BlockRule.NEW_ID,
        name,
        true,
        setOf(target),
        listOf(ScheduledSlot(TimeSlot(LocalTime.of(fromHour, 0), LocalTime.of(toHour, 0)), DayOfWeek.entries.toSet())),
    )

    @Test
    fun showsTheRulesBlockingNowAndEachBlockedTargetWithItsCause() {
        runBlocking {
            app.ruleRepository.save(blockRule("Work", 9, 17, Target.App("com.instagram.android")))
            app.ruleRepository.save(blockRule("Night", 22, 23, Target.App("com.twitter.android")))
            app.manualBlockRepository.create(
                setOf(Target.Domain("youtube.com")),
                java.time.LocalDateTime.of(2026, 12, 15, 9, 0),
                java.time.LocalDateTime.of(2026, 12, 15, 11, 0),
            )
        }

        diagnostics {
            waitFor("Work")
            compose.onNodeWithText("Night").assertDoesNotExist()
            compose.onNodeWithText("Instagram").assertExists()
            compose.onNodeWithText("Motivo: Work").assertExists()
            compose.onNodeWithText("Sitio: youtube.com").assertExists()
            compose.onNodeWithText("Motivo: Bloqueo manual").assertExists()
            compose.onNodeWithText("X").assertDoesNotExist()
        }
    }

    @Test
    fun aRuleOnEssentialAppsOnlyIsListedSayingThatItBlocksNothing() {
        runBlocking { app.ruleRepository.save(blockRule("Self", 9, 17, Target.App(app.packageName))) }

        diagnostics {
            waitFor("Self")
            compose.onNodeWithText("No bloquea: sus objetivos son apps esenciales.").assertExists()
            compose.onNodeWithText("Ninguna regla está bloqueando ahora.").assertDoesNotExist()
            compose.onNodeWithText("No hay nada bloqueado ahora.").assertExists()
        }
    }

    @Test
    fun aFailureReadingTheBlocksIsShownInsteadOfTheOldOnes() {
        runBlocking { app.ruleRepository.save(blockRule("Work", 9, 17, Target.App("com.instagram.android"))) }

        diagnostics {
            waitFor("Work")

            moveToState(Lifecycle.State.STARTED)
            app.openOrCreateDatabase("syt.db", Context.MODE_PRIVATE, null).use { it.execSQL("DROP TABLE manual_blocks") }
            moveToState(Lifecycle.State.RESUMED)

            waitFor("No se pudieron leer los bloqueos. El detalle está en el log.")
            compose.onNodeWithText("Work").assertDoesNotExist()
        }
    }

    @Test
    fun theServiceConnectingWithTheScreenInFrontMakesAccessibilityActive() {
        enableAccessibility(true)

        diagnostics {
            waitForState(SystemPermission.Accessibility, "Otorgado, sin conectar")

            Robolectric.setupService(ControlService::class.java).onServiceConnected()

            waitForActive(SystemPermission.Accessibility)
        }
    }

    @Test
    fun theNotificationListenerConnectingWithTheScreenInFrontMakesItsAccessActive() {
        giveNotificationAccess()

        diagnostics {
            waitForState(SystemPermission.Notifications, "Otorgado, sin conectar")

            Robolectric.setupService(NotificationService::class.java).onListenerConnected()

            waitForActive(SystemPermission.Notifications)
        }
    }

    @Test
    fun saysWhenNothingIsBlocked() {
        diagnostics {
            waitFor("No hay nada bloqueado ahora.")
            compose.onNodeWithText("Ninguna regla está bloqueando ahora.").assertExists()
            assertNull(app.controlService)
        }
    }

    @Test
    fun settingsOpensDiagnostics() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            waitFor("Diagnóstico")
            compose.onNodeWithText("Diagnóstico").performScrollTo().performClick()
            compose.waitForIdle()

            var intent: Intent? = null
            scenario.onActivity { intent = shadowOf(it).nextStartedActivity }
            assertEquals(DiagnosticsActivity::class.java.name, intent?.component?.className)
        }
    }
}
