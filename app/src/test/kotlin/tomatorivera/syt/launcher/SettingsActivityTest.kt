package tomatorivera.syt.launcher

import tomatorivera.syt.launcher.rules.TimeSlot
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.ScheduledSlot
import tomatorivera.syt.launcher.rules.Rule as DomainRule
import tomatorivera.syt.launcher.rules.BlockedAttempt
import tomatorivera.syt.launcher.rules.BlockDuringRule
import tomatorivera.syt.launcher.rules.BlockCause
import org.robolectric.annotation.Config
import kotlinx.coroutines.runBlocking
import java.time.LocalTime
import java.time.LocalDateTime
import java.time.Duration
import androidx.test.core.app.ApplicationProvider
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.SemanticsMatcher
import android.os.Looper
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import org.robolectric.Shadows.shadowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog

@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class SettingsActivityTest {

    @get:Rule
    val compose = createAndroidComposeRule<SettingsActivity>()

    @Test
    fun opensSettingsWithTheAppVersion() {
        compose.onNodeWithText("Configuración").assertIsDisplayed()
        compose.onNodeWithText("Versión ${BuildConfig.VERSION_NAME}").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun appStartIsLogged() {
        assertTrue(DiagnosticLog.current.readAll().contains("App started, version ${BuildConfig.VERSION_NAME}"))
    }

    @Test
    fun eachRowOpensItsScreen() {
        listOf(
            "Reglas" to RulesActivity::class.java,
            "Bloqueo manual" to ManualBlockActivity::class.java,
            "Pedido de razón" to ReasonPromptsActivity::class.java,
            "Favoritas" to FavoritesActivity::class.java,
            "Fondo" to WallpaperActivity::class.java,
            "Apps que notifican" to NotificationLevelsActivity::class.java,
            "Historial" to HistoryActivity::class.java,
            "Diagnóstico" to DiagnosticsActivity::class.java,
        ).forEach { (row, screen) ->
            // The first time, Settings may also have opened the permission wizard.
            compose.onNodeWithText(row).performScrollTo().performClick()
            compose.waitForIdle()

            assertEquals(row, screen.name, shadowOf(compose.activity).nextStartedActivity?.component?.className)
            while (shadowOf(compose.activity).nextStartedActivity != null) Unit
        }
    }

    private val app get() = ApplicationProvider.getApplicationContext<SytApplication>()

    private fun waitFor(matcher: SemanticsMatcher) =
        compose.waitUntil(5_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }

    /** The row named [name] says [state]. */
    private fun assertRow(name: String, state: String) = waitFor(hasText(name) and hasText(state) and hasClickAction())

    @Test
    fun eachRowSaysHowItStands() {
        runBlocking {
            app.ruleRepository.save(
                BlockDuringRule(
                    DomainRule.NEW_ID, "Day", true, setOf(Target.App("com.instagram.android")),
                    listOf(ScheduledSlot.everyDay(TimeSlot(LocalTime.of(0, 0), LocalTime.of(23, 59)))),
                ),
            )
            app.reasonRepository.mark(setOf(Target.Domain("youtube.com")))
            app.favoriteRepository.reorder { listOf("com.instagram.android", "com.twitter.android") }
        }

        assertRow("Reglas", "1 activa")
        assertRow("Pedido de razón", "1 sitio")
        assertRow("Favoritas", "2")
        assertRow("Fondo", "Del sistema")
        assertRow("Pantalla de inicio", "No activa")
        assertRow("Apps que notifican", "Falta elegir")
        assertRow("Borrar filtradas", "7 días")
        assertRow("Historial", "0")
        // Every permission of a new install.
        assertRow("Diagnóstico", "Faltan 4")
    }

    @Test
    fun theHistoryRowCountsTheWeekInProgressAlsoAfterItChanges() {
        runBlocking {
            app.blockedAttempts.record(
                BlockedAttempt(
                    Target.App("com.instagram.android"), LocalDateTime.now(app.clock), listOf(BlockCause.ByRule(1, "Day")),
                ),
            )
        }
        assertRow("Historial", "1")

        (app as TestSytApplication).clock.set(app.clock.instant() + Duration.ofDays(7))
        app.sendBroadcast(Intent(Intent.ACTION_TIME_TICK))
        shadowOf(Looper.getMainLooper()).idle()

        assertRow("Historial", "0")
    }
}
