package tomatorivera.syt.launcher

import android.app.AlarmManager
import android.content.ComponentName
import android.content.Intent
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ApplicationProvider
import java.time.Instant
import java.time.LocalTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.rules.AllowOnlyRule
import tomatorivera.syt.launcher.rules.BlockDuringRule
import tomatorivera.syt.launcher.rules.Rule
import tomatorivera.syt.launcher.rules.ScheduledSlot
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.TimeSlot

/** The clock of [TestSytApplication] starts at 2026-12-15 10:00 UTC and the tests move it to the edge they fire. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class ReevaluationTest {
    private val app = ApplicationProvider.getApplicationContext<SytApplication>()
    private val clock get() = ApplicationProvider.getApplicationContext<TestSytApplication>().clock
    private lateinit var service: ControlService

    @Before
    fun startServiceWithTheRulesLoaded() {
        for (pkg in listOf(INSTAGRAM, app.packageName)) {
            shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(pkg, ACTIVITY))
        }
        // Instagram may be used from 10:00 to 13:00, in two adjacent slots so that 12:00 is an edge that changes nothing.
        save(AllowOnlyRule(Rule.NEW_ID, "Morning", true, setOf(Target.App(INSTAGRAM)), listOf(slot(10, 12), slot(12, 13))))
        service = Robolectric.setupService(ControlService::class.java)
        service.onServiceConnected()
        // The service reads the rules and sets its alarm in the background.
        awaitUntil("the service to load the rules") { service.loadedRestrictions.rules.isNotEmpty() }
        awaitUntil("the alarm of the connected service") { logged("because the control service connected") }
    }

    private fun slot(start: Int, end: Int) = ScheduledSlot.everyDay(TimeSlot(LocalTime.of(start, 0), LocalTime.of(end, 0)))

    private fun save(rule: tomatorivera.syt.launcher.rules.SlotRule) = runBlocking { app.ruleRepository.save(rule) }

    private fun windowChanged(pkg: String) {
        val event = AccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
        event.packageName = pkg
        event.className = ACTIVITY
        event.eventTime = SystemClock.uptimeMillis()
        service.onAccessibilityEvent(event)
    }

    private val alarms get() = shadowOf(app.getSystemService(AlarmManager::class.java))

    /**
     * Takes the next alarm out, as Android does when it fires, moves the clock to its time and sends its intent.
     * (The shadow's own `fireAlarm` cancels the alarm's intent after sending it, which would also cancel the next
     * alarm that the receiver sets in the background.) The receiver sets the next alarm in the background, so this
     * returns once it has: a test must not leave that work running into the next one.
     */
    private fun fireNextAlarm(): Instant {
        val alarm = requireNotNull(alarms.nextScheduledAlarm) { "No alarm is set" }
        val at = Instant.ofEpochMilli(alarm.triggerAtTime)
        clock.set(at)
        requireNotNull(alarm.operation) { "The alarm has no intent" }.send()
        shadowOf(Looper.getMainLooper()).idle()
        val fired = timesLogged("Alarm fired")
        awaitUntil("the alarm to be set after firing") { timesLogged("because the alarm fired") >= fired }
        return at
    }

    private fun timesLogged(text: String) = DiagnosticLog.current.readAll().split(text).size - 1

    private fun startedBlockScreen(): BlockRequest? = shadowOf(app).nextStartedActivity?.let(BlockRequest::from)

    private fun logged(text: String) = DiagnosticLog.current.readAll().contains(text)

    @Test
    fun whenTheBlockStartsWhileTheAppIsInUseTheBlockScreenOpens() {
        windowChanged(INSTAGRAM)
        assertNull(shadowOf(app).nextStartedActivity)

        assertEquals(Instant.parse("2026-12-15T12:00:00Z"), fireNextAlarm())
        assertNull(shadowOf(app).nextStartedActivity)
        assertEquals(Instant.parse("2026-12-15T13:00:00Z"), fireNextAlarm())

        val request = startedBlockScreen()
        assertEquals(INSTAGRAM, request?.packageName)
        assertEquals(listOf("Morning"), request?.causeNames)
    }

    @Test
    fun whenTheAppIsStillAllowedNothingOpens() {
        windowChanged(INSTAGRAM)

        assertEquals(Instant.parse("2026-12-15T12:00:00Z"), fireNextAlarm())

        assertNull(shadowOf(app).nextStartedActivity)
        assertEquals(true, logged("Reevaluating the foreground app $INSTAGRAM"))
    }

    @Test
    fun afterTheAlarmTheNextOneIsSet() {
        windowChanged(INSTAGRAM)

        fireNextAlarm()

        assertEquals(Instant.parse("2026-12-15T13:00:00Z").toEpochMilli(), alarms.peekNextScheduledAlarm()?.triggerAtTime)
    }

    @Test
    fun withTheScreenOffNothingOpens() {
        windowChanged(INSTAGRAM)
        shadowOf(app.getSystemService(PowerManager::class.java)).turnScreenOn(false)
        fireNextAlarm()
        fireNextAlarm()

        assertNull(shadowOf(app).nextStartedActivity)
        assertEquals(true, logged("Reevaluation skipped: the screen is off"))
    }

    @Test
    fun afterVisitingSytTheAppIsNoLongerTheForegroundOne() {
        windowChanged(INSTAGRAM)
        windowChanged(app.packageName)
        fireNextAlarm()
        fireNextAlarm()

        assertNull(shadowOf(app).nextStartedActivity)
        assertEquals(true, logged("Reevaluation: no app in the foreground"))
    }

    @Test
    fun anAppWhoseBlockScreenIsAlreadyUpIsNotBlockedAgain() {
        windowChanged(INSTAGRAM)
        fireNextAlarm()
        fireNextAlarm()
        assertNotNull(shadowOf(app).nextStartedActivity)

        assertEquals(Instant.parse("2026-12-16T10:00:00Z"), fireNextAlarm())

        assertNull(shadowOf(app).nextStartedActivity)
        assertEquals(true, logged("Reevaluation: $INSTAGRAM already has its block screen up"))
    }

    /** A fresh service instance, as after the process was killed: it has seen no window event. */
    private fun connectRestartedService(): ControlService {
        val connected = "because the control service connected"
        val before = timesLogged(connected)
        val restarted = Robolectric.buildService(ControlService::class.java).create().get()
        restarted.onServiceConnected()
        awaitUntil("the restarted service to load the rules") { restarted.loadedRestrictions.rules.isNotEmpty() }
        // Left running, its alarm would be set during the next test, with this test's app.
        awaitUntil("the alarm of the restarted service") { timesLogged(connected) > before }
        return restarted
    }

    @Test
    fun afterAProcessRestartTheForegroundAppIsFoundFromTheActiveWindow() {
        val restarted = connectRestartedService()
        shadowOf(restarted).setRootInActiveWindow(AccessibilityNodeInfo().apply { packageName = INSTAGRAM })
        clock.set(Instant.parse("2026-12-15T13:00:00Z"))

        restarted.reevaluateForeground()

        assertEquals(INSTAGRAM, startedBlockScreen()?.packageName)
    }

    @Test
    fun afterAProcessRestartSytOrNoActiveWindowOpensNothing() {
        val restarted = connectRestartedService()
        clock.set(Instant.parse("2026-12-15T13:00:00Z"))

        restarted.reevaluateForeground()
        shadowOf(restarted).setRootInActiveWindow(AccessibilityNodeInfo().apply { packageName = app.packageName })
        restarted.reevaluateForeground()

        assertNull(shadowOf(app).nextStartedActivity)
    }

    @Test
    fun theFiredAlarmAndTheReevaluationAreLogged() {
        windowChanged(INSTAGRAM)

        fireNextAlarm()

        assertEquals(true, logged("Alarm fired"))
        assertEquals(true, logged("Reevaluating the foreground app $INSTAGRAM"))
    }

    private companion object {
        const val INSTAGRAM = "com.instagram.android"
        const val ACTIVITY = "com.example.MainActivity"
    }
}
