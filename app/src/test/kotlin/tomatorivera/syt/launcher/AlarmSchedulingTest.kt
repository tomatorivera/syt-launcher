package tomatorivera.syt.launcher

import android.app.AlarmManager
import androidx.test.core.app.ApplicationProvider
import java.time.Instant
import java.time.LocalTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.rules.AllowOnlyRule
import tomatorivera.syt.launcher.rules.BlockDuringRule
import tomatorivera.syt.launcher.rules.Rule
import tomatorivera.syt.launcher.rules.ScheduledSlot
import tomatorivera.syt.launcher.rules.SlotRule
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.TimeSlot

/** The clock of [TestSytApplication] is fixed at 2026-12-15 10:00 UTC. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class AlarmSchedulingTest {
    private val app = ApplicationProvider.getApplicationContext<SytApplication>()
    private val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))

    private fun slot(start: Int, end: Int) = ScheduledSlot.everyDay(TimeSlot(LocalTime.of(start, 0), LocalTime.of(end, 0)))

    private fun blockDuring(start: Int, end: Int, active: Boolean = true) =
        BlockDuringRule(Rule.NEW_ID, "Work", active, setOf(Target.App("com.instagram.android")), listOf(slot(start, end)))

    private fun save(rule: SlotRule) = runBlocking { app.ruleRepository.save(rule) }

    private fun at(time: String) = Instant.parse("2026-12-15T${time}:00Z").toEpochMilli()

    @Test
    fun savingARuleSetsAnExactAlarmForTheNextEdge() {
        save(blockDuring(13, 14))

        val alarm = alarms.peekNextScheduledAlarm()
        assertNotNull(alarm)
        assertEquals(at("13:00"), alarm?.triggerAtTime)
        assertEquals(AlarmManager.RTC_WAKEUP, alarm?.type)
        assertEquals(ReevaluationReceiver::class.java.name, alarm?.operation?.let { shadowOf(it).savedIntents.single().component?.className })
    }

    @Test
    fun theNextEdgeCanBeTheEndOfASlotAlreadyRunning() {
        save(AllowOnlyRule(Rule.NEW_ID, "Lunch", true, setOf(Target.App("com.instagram.android")), listOf(slot(9, 12))))

        assertEquals(at("12:00"), alarms.peekNextScheduledAlarm()?.triggerAtTime)
    }

    @Test
    fun thereIsOnlyOneAlarmAndEachChangeReplacesIt() {
        save(blockDuring(13, 14))
        val id = save(blockDuring(16, 17))
        assertEquals(1, alarms.scheduledAlarms.size)
        assertEquals(at("13:00"), alarms.peekNextScheduledAlarm()?.triggerAtTime)

        runBlocking { app.ruleRepository.delete(id) }
        assertEquals(1, alarms.scheduledAlarms.size)
        assertEquals(at("13:00"), alarms.peekNextScheduledAlarm()?.triggerAtTime)
    }

    @Test
    fun deletingTheLastActiveRuleLeavesNoAlarm() {
        val id = save(blockDuring(13, 14))
        assertNotNull(alarms.peekNextScheduledAlarm())

        runBlocking { app.ruleRepository.delete(id) }

        assertNull(alarms.peekNextScheduledAlarm())
    }

    @Test
    fun turningTheLastActiveRuleOffLeavesNoAlarmAndOnSetsItAgain() {
        val id = save(blockDuring(13, 14))

        runBlocking { app.ruleRepository.setActive(id, false) }
        assertNull(alarms.peekNextScheduledAlarm())

        runBlocking { app.ruleRepository.setActive(id, true) }
        assertEquals(at("13:00"), alarms.peekNextScheduledAlarm()?.triggerAtTime)
    }

    @Test
    fun schedulingAndItsReasonAreLogged() {
        save(blockDuring(13, 14))

        val log = DiagnosticLog.current.readAll()
        assertEquals(true, log.contains("Alarm set for 2026-12-15T13:00 because the rules changed"))
    }

    @Test
    fun withoutPermissionForExactAlarmsAnInexactOneIsSetAndTheWarningIsLogged() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)

        save(blockDuring(13, 14))

        assertEquals(at("13:00"), alarms.peekNextScheduledAlarm()?.triggerAtTime)
        assertEquals(true, DiagnosticLog.current.readAll().contains("Exact alarms are not allowed: inexact alarm set for 2026-12-15T13:00"))
    }

    @Test
    fun itReportsWhetherAndroidAllowsExactAlarms() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        assertEquals(true, app.alarmScheduler.canScheduleExactAlarms)

        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        assertEquals(false, app.alarmScheduler.canScheduleExactAlarms)
    }
}
