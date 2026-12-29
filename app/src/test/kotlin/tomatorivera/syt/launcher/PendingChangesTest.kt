package tomatorivera.syt.launcher

import android.app.AlarmManager
import android.content.Intent
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.TimeZone
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.rules.Access
import tomatorivera.syt.launcher.rules.BlockDuringRule
import tomatorivera.syt.launcher.rules.DeleteRule
import tomatorivera.syt.launcher.rules.Rule as DomainRule
import tomatorivera.syt.launcher.rules.SaveRule
import tomatorivera.syt.launcher.rules.ScheduledSlot
import tomatorivera.syt.launcher.rules.SetRuleActive
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.TimeSlot
import tomatorivera.syt.launcher.rules.evaluate

private const val WAIT_MS = 10_000L
private val INSTAGRAM = Target.App("com.instagram.android")

private val app get() = ApplicationProvider.getApplicationContext<TestSytApplication>()

private val alarms get() = shadowOf(app.getSystemService(AlarmManager::class.java))

private fun rules() = runBlocking { app.ruleRepository.rules.first() }

private fun pending() = runBlocking { app.configChanges.pending.first() }

private fun allDay(name: String = "Day") = BlockDuringRule(
    DomainRule.NEW_ID,
    name,
    true,
    setOf(INSTAGRAM),
    listOf(ScheduledSlot.everyDay(TimeSlot(LocalTime.of(0, 0), LocalTime.of(23, 59)))),
)

private fun isBlocked(): Boolean = runBlocking {
    evaluate(app.restrictions.first(), INSTAGRAM, LocalDateTime.now(app.clock)) is Access.Blocked
}

private fun submit(request: tomatorivera.syt.launcher.rules.ChangeRequest) = runBlocking { app.configChanges.submit(request) }

private fun storeRule(name: String = "Day") = runBlocking { app.ruleRepository.save(allDay(name)) }

private fun passTheWait() = app.clock.set(app.clock.instant() + app.changeDelay)

/** The clock of [TestSytApplication] is fixed at 10:00 on 2026-12-15 until a test moves it; the wait is 24 hours. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class ConfigChangesTest {
    private val due = Instant.parse("2026-12-16T10:00:00Z")

    @Test
    fun aLooseningChangeWaitsAndTheAlarmIsSetForIt() {
        val id = storeRule()

        assertEquals(ChangeResult.Delayed(due), submit(DeleteRule(id)))

        assertEquals(true, isBlocked())
        assertEquals(listOf(DeleteRule(id)), pending().map { it.request })
        // The rule's own end comes first; the pending change is next after it.
        app.clock.set(Instant.parse("2026-12-16T00:00:30Z"))
        runBlocking { app.alarmScheduler.reschedule(RescheduleReason.TimeChanged) }
        assertEquals(due.toEpochMilli(), alarms.peekNextScheduledAlarm()?.triggerAtTime)
    }

    @Test
    fun itIsNotAppliedBeforeItsTimeAndApplyingItAgainChangesNothing() {
        val id = storeRule()
        submit(DeleteRule(id))

        app.clock.set(due - Duration.ofSeconds(1))
        assertEquals(false, runBlocking { app.configChanges.applyDue() })
        assertEquals(1, rules().size)

        app.clock.set(due)
        assertEquals(true, runBlocking { app.configChanges.applyDue() })
        assertEquals(false, runBlocking { app.configChanges.applyDue() })
        assertEquals(emptyList<DomainRule>(), rules())
        assertEquals(0, pending().size)
    }

    @Test
    fun changingTheTimeZoneDoesNotShortenTheWait() {
        val id = storeRule()
        submit(DeleteRule(id))

        TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Kiritimati"))
        app.clock.set(due - Duration.ofHours(1))

        assertEquals(false, runBlocking { app.configChanges.applyDue() })
        assertEquals(1, rules().size)
    }

    @Test
    fun aPendingChangeOfARuleThatIsGoneIsDiscarded() {
        val id = storeRule()
        submit(SetRuleActive(id, false))
        runBlocking { app.ruleRepository.delete(id) }
        passTheWait()

        runBlocking { app.configChanges.applyDue() }

        assertEquals(0, pending().size)
        assertEquals(emptyList<DomainRule>(), rules())
    }

    @Test
    fun aRuleWithAPendingChangeRejectsAnotherOne() {
        val id = storeRule()
        submit(DeleteRule(id))

        assertEquals(ChangeResult.Locked, submit(SaveRule(rules().single().let { it as BlockDuringRule }.copy(name = "Other"))))
        assertEquals("Day", rules().single().name)
    }

    @Test
    fun aPendingEditKeepsTheOldVersionAndThenAppliesWhole() {
        val id = storeRule()
        val edited = (rules().single() as BlockDuringRule).copy(
            name = "Short, \"quoted\" | 100%",
            targets = setOf(Target.Domain("youtube.com")),
            slots = listOf(ScheduledSlot(TimeSlot(LocalTime.of(23, 0), LocalTime.of(9, 0)), setOf(java.time.DayOfWeek.MONDAY))),
        )

        submit(SaveRule(edited))
        assertEquals("Day", rules().single().name)
        assertEquals(listOf(SaveRule(edited)), pending().map { it.request })

        passTheWait()
        runBlocking { app.configChanges.applyDue() }
        assertEquals(edited.copy(id = id), rules().single())
    }

    @Test
    fun cancellingLeavesTheRuleAsItWas() {
        val id = storeRule()
        submit(DeleteRule(id))

        runBlocking { app.configChanges.cancel(pending().single().id) }
        passTheWait()
        runBlocking { app.configChanges.applyDue() }

        assertEquals(listOf(id), rules().map { it.id })
        assertEquals(true, DiagnosticLog.current.readAll().contains("Cancelled pending change"))
    }

    @Test
    fun theLogSaysWhatWasAskedAndWhenItAppliesWithoutNames() {
        val id = storeRule("Secret name")
        submit(DeleteRule(id))
        passTheWait()
        runBlocking { app.configChanges.applyDue() }

        val log = DiagnosticLog.current.readAll()
        assertEquals(true, log.contains("Requested deleting rule $id: loosening, applies at 2026-12-16T10:00"))
        assertEquals(true, log.contains("Applied pending change 1 (deleting rule $id)"))
        assertEquals(false, log.contains("Secret name"))
    }

    @Test
    fun restartingThePhoneAppliesWhatBecameDueWhileItWasOff() {
        val id = storeRule()
        submit(DeleteRule(id))
        passTheWait()

        app.sendBroadcast(Intent(Intent.ACTION_BOOT_COMPLETED))
        shadowOf(Looper.getMainLooper()).idle()

        awaitUntil("the pending change to be applied") { rules().isEmpty() }
        awaitUntil("the alarm to be settled") {
            DiagnosticLog.current.readAll().contains("because the phone restarted")
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class PendingChangesScreenTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private fun waitFor(text: String) =
        compose.waitUntil(WAIT_MS) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun settingsListsThePendingChangeWithItsCountdownAndCancelsIt() {
        val id = storeRule()
        submit(DeleteRule(id))
        ActivityScenario.launch(SettingsActivity::class.java).use {
            waitFor("Borrar la regla \"Day\"")
            compose.onNodeWithText("Se aplica en 24 h 0 min 0 s").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Tiene un cambio pendiente").performScrollTo().assertIsDisplayed()

            app.clock.set(app.clock.instant() + Duration.ofSeconds(61))
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
            compose.mainClock.advanceTimeBy(1_000)
            waitFor("Se aplica en 23 h 58 min 59 s")

            compose.onNodeWithText("Cancelar cambio").performScrollTo().performClick()
            waitFor("No hay cambios pendientes.")
        }
        assertEquals(listOf(id), rules().map { it.id })
    }

    @Test
    fun openingSettingsAppliesWhatIsAlreadyDue() {
        val id = storeRule()
        submit(DeleteRule(id))
        passTheWait()

        ActivityScenario.launch(SettingsActivity::class.java).use {
            waitFor("Todavía no hay reglas.")
            awaitUntil("the change to be applied") {
                shadowOf(Looper.getMainLooper()).idle()
                DiagnosticLog.current.readAll().contains("because pending changes were applied")
            }
        }
        assertEquals(emptyList<DomainRule>(), rules())
    }

    @Test
    fun aRuleWithAPendingChangeCannotBeEdited() {
        val id = storeRule()
        submit(DeleteRule(id))
        val editor = Intent(app, RuleEditorActivity::class.java).putExtra(RuleEditorActivity.EXTRA_RULE_ID, id)

        ActivityScenario.launch<RuleEditorActivity>(editor).use {
            waitFor("Esta regla tiene un cambio pendiente. Cancelalo en Configuración o esperá a que se aplique para editarla.")
            compose.onNodeWithText("Guardar").performScrollTo().assertIsNotEnabled()
        }
    }

    @Test
    fun savingALooseningEditSaysWhenItApplies() {
        val id = storeRule()
        val editor = Intent(app, RuleEditorActivity::class.java).putExtra(RuleEditorActivity.EXTRA_RULE_ID, id)

        ActivityScenario.launch<RuleEditorActivity>(editor).use {
            waitFor("Day")
            compose.onNodeWithText("No molestar").performScrollTo().performClick()
            compose.onNodeWithText("Guardar").performScrollTo().performClick()
            awaitUntil("the result to be told") {
                shadowOf(Looper.getMainLooper()).idle()
                ShadowToast.getTextOfLatestToast() != null
            }
        }

        assertEquals("Queda pendiente: se aplica el 16/12 a las 10:00", ShadowToast.getTextOfLatestToast())
        assertEquals(true, rules().single() is BlockDuringRule)
    }
}
