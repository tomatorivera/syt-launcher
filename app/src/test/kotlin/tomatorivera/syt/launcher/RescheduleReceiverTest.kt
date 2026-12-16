package tomatorivera.syt.launcher

import android.app.AlarmManager
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import java.time.Instant
import java.time.LocalTime
import java.util.TimeZone
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.rules.BlockDuringRule
import tomatorivera.syt.launcher.rules.Rule
import tomatorivera.syt.launcher.rules.ScheduledSlot
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.TimeSlot

/** After a restart, an update or a change of time Android no longer has the alarm, or has it for the wrong time. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class RescheduleReceiverTest {
    private val app = ApplicationProvider.getApplicationContext<SytApplication>()
    private val clock get() = ApplicationProvider.getApplicationContext<TestSytApplication>().clock
    private val alarms get() = shadowOf(app.getSystemService(AlarmManager::class.java))

    @Before
    fun saveARuleAndLoseItsAlarm() {
        val slot = ScheduledSlot.everyDay(TimeSlot(LocalTime.of(13, 0), LocalTime.of(14, 0)))
        runBlocking {
            app.ruleRepository.save(BlockDuringRule(Rule.NEW_ID, "Work", true, setOf(Target.App("com.instagram.android")), listOf(slot)))
        }
        assertEquals(at("13:00"), alarms.nextScheduledAlarm?.triggerAtTime)
        assertNull(alarms.peekNextScheduledAlarm())
    }

    private fun at(time: String) = Instant.parse("2026-12-15T${time}:00Z").toEpochMilli()

    private fun broadcast(action: String) {
        app.sendBroadcast(Intent(action))
        shadowOf(Looper.getMainLooper()).idle()
        awaitUntil("the alarm to be set again") { alarms.peekNextScheduledAlarm() != null }
    }

    private fun logged(text: String) = DiagnosticLog.current.readAll().contains(text)

    @Test
    fun restartingThePhoneSetsTheAlarmAgain() {
        broadcast(Intent.ACTION_BOOT_COMPLETED)

        assertEquals(at("13:00"), alarms.peekNextScheduledAlarm()?.triggerAtTime)
        assertEquals(true, logged("Alarm set for 2026-12-15T13:00 because the phone restarted"))
    }

    @Test
    fun updatingSytSetsTheAlarmAgain() {
        broadcast(Intent.ACTION_MY_PACKAGE_REPLACED)

        assertEquals(at("13:00"), alarms.peekNextScheduledAlarm()?.triggerAtTime)
        assertEquals(true, logged("because syt was updated"))
    }

    @Test
    fun changingTheTimeSetsTheAlarmForTheNewTime() {
        clock.set(Instant.parse("2026-12-15T13:30:00Z"))

        broadcast("android.intent.action.TIME_SET")

        assertEquals(at("14:00"), alarms.peekNextScheduledAlarm()?.triggerAtTime)
        assertEquals(true, logged("because the time changed"))
    }

    @Test
    fun changingTheTimeZoneSetsTheAlarmForTheNewLocalTime() {
        // 10:00 UTC is 19:00 in Tokyo (UTC+9), past today's slot: the next edge is 13:00 there tomorrow, 04:00 UTC.
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))

        broadcast(Intent.ACTION_TIMEZONE_CHANGED)

        assertEquals(Instant.parse("2026-12-16T04:00:00Z").toEpochMilli(), alarms.peekNextScheduledAlarm()?.triggerAtTime)
        assertEquals(true, logged("Alarm set for 2026-12-16T13:00 because the time zone changed"))
    }
}
