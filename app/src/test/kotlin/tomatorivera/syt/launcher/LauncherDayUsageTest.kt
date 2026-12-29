package tomatorivera.syt.launcher

import android.app.KeyguardManager
import android.content.Intent
import android.os.Looper
import android.os.PowerManager
import android.view.accessibility.AccessibilityEvent
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import tomatorivera.syt.launcher.data.DayUsageStore
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.rules.DayUsage

/**
 * The clock of [TestSytApplication] is fixed at 10:00 on 2026-12-15, in UTC, and the phone starts in use: screen on and
 * unlocked.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class LauncherDayUsageTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<TestSytApplication>()
    private var scenario: ActivityScenario<LauncherActivity>? = null

    @After
    fun close() {
        scenario?.close()
    }

    private fun open() {
        scenario = ActivityScenario.launch(LauncherActivity::class.java)
    }

    private fun at(time: String) = app.clock.set(Instant.parse("2026-12-15T$time:00Z"))

    private fun broadcast(action: String) {
        app.sendBroadcast(Intent(action))
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun screenOff() {
        shadowOf(app.getSystemService(PowerManager::class.java)).setIsInteractive(false)
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(true)
        broadcast(Intent.ACTION_SCREEN_OFF)
    }

    private fun screenOn() {
        shadowOf(app.getSystemService(PowerManager::class.java)).setIsInteractive(true)
        broadcast(Intent.ACTION_SCREEN_ON)
    }

    private fun unlock() {
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(false)
        broadcast(Intent.ACTION_USER_PRESENT)
    }

    private fun stored() = DayUsageStore(app).read()

    private fun usage(minutes: Long, unlocks: Int) =
        DayUsage(LocalDate.of(2026, 12, 15), Duration.ofMinutes(minutes), unlocks)

    private fun waitForText(text: String) =
        compose.waitUntil(5_000) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun showsTheUnlocksAndTheTimeInUse() {
        at("11:00")
        screenOff()
        at("11:30")
        screenOn()
        at("11:40")
        unlock()
        at("11:55")
        open()

        waitForText("1 h 15 min de uso hoy")
        compose.onNodeWithText("1 desbloqueo").assertExists()
    }

    @Test
    fun aNewMinuteAndAnUnlockUpdateTheHomePageInView() {
        open()
        waitForText("0 h 0 min de uso hoy")

        at("10:01")
        broadcast(Intent.ACTION_TIME_TICK)
        waitForText("0 h 1 min de uso hoy")

        unlock()
        waitForText("1 desbloqueo")
    }

    @Test
    fun theTotalsStartAgainWhenTheDayChangesInView() {
        unlock()
        open()
        waitForText("1 desbloqueo")

        app.clock.set(Instant.parse("2026-12-16T00:00:00Z"))
        broadcast(Intent.ACTION_TIME_TICK)

        waitForText("0 desbloqueos")
    }

    @Test
    fun theCountSurvivesANewProcessWithoutCountingTheTimeItWasDead() {
        unlock()
        at("10:20")
        app.dayUsageTracker.observe()
        app.dayUsageTracker.stop()

        at("12:00")
        app.startDayUsageCount()
        open()
        waitForText("0 h 20 min de uso hoy")
        compose.onNodeWithText("1 desbloqueo").assertExists()

        at("12:05")
        screenOff()
        assertEquals(usage(25, 1), stored())
    }

    @Test
    fun theAlarmStoresTheTimeUpToNow() {
        at("10:30")
        app.sendBroadcast(Intent(app, ReevaluationReceiver::class.java))
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(usage(30, 0), stored())
        // The alarm is also set again, off the main thread; it must not outlive the test.
        awaitUntil("the alarm to be set after firing") {
            DiagnosticLog.current.readAll().contains("because the alarm fired")
        }
    }

    @Test
    fun accessibilityEventsStoreTheTimeAtMostOnceAMinute() {
        val service = Robolectric.setupService(ControlService::class.java)
        fun event() = service.onAccessibilityEvent(AccessibilityEvent(AccessibilityEvent.TYPE_VIEW_CLICKED))

        at("10:10")
        event()
        assertEquals(usage(10, 0), stored())

        app.clock.set(Instant.parse("2026-12-15T10:10:59Z"))
        event()
        assertEquals(usage(10, 0), stored())

        at("10:11")
        event()
        assertEquals(usage(11, 0), stored())
    }
}
