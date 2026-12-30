package tomatorivera.syt.launcher

import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Intent
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import tomatorivera.syt.launcher.data.DayUsageStore
import tomatorivera.syt.launcher.data.InstalledApp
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

    /** Lets the time pass up to [time], on the clock and since the boot. */
    private fun at(time: String) {
        val next = LocalDate.of(2026, 12, 15).atTime(LocalTime.parse(time)).toInstant(ZoneOffset.UTC)
        ShadowSystemClock.advanceBy(Duration.between(app.clock.instant(), next))
        app.clock.set(next)
    }

    private fun broadcast(action: String) {
        app.sendBroadcast(Intent(action))
        shadowOf(Looper.getMainLooper()).idle()
    }

    /** The phone stops being in use, before Android says so. */
    private fun goDark() {
        shadowOf(app.getSystemService(PowerManager::class.java)).setIsInteractive(false)
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(true)
    }

    private fun screenOff() {
        goDark()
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

    /** Its receivers die with it. */
    private fun killTheProcess() {
        shadowOf(app).registeredReceivers.map { it.broadcastReceiver }
            .filter { it.javaClass.name.startsWith(DayUsageTracker::class.java.name) }
            // Registered once per filter, and unregistering it drops both.
            .distinct()
            .forEach(app::unregisterReceiver)
    }

    private fun stored() = DayUsageStore(app).read()

    private fun usage(minutes: Long, unlocks: Int) =
        DayUsage(LocalDate.of(2026, 12, 15), Duration.ofMinutes(minutes), unlocks)

    private fun waitForDescription(description: String) = compose.waitUntil(5_000) {
        compose.onAllNodes(hasContentDescription(description)).fetchSemanticsNodes().isNotEmpty()
    }

    @Test
    @Config(qualifiers = "w360dp-h360dp")
    fun whenTheHomePageScrollsTheFavoritesStayApartFromTheTotals() {
        // More favorites than fit on the screen.
        val favorites = (1..8).map { InstalledApp("com.example.app$it", "App $it", "com.example.app$it.Main") }
        app.apps = favorites
        // No notices, so the totals are what is right above the favorites.
        Settings.Secure.putString(
            app.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ComponentName(app, ControlService::class.java).flattenToString(),
        )
        shadowOf(app.getSystemService(PowerManager::class.java)).setIgnoringBatteryOptimizations(app.packageName, true)
        runBlocking { favorites.forEach { app.favoriteRepository.add(it.packageName) } }
        open()
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText(favorites.first().label)).fetchSemanticsNodes().isNotEmpty()
        }
        waitForDescription("0 h 0 min de uso hoy")

        val totals = compose.onNodeWithContentDescription("0 h 0 min de uso hoy").getUnclippedBoundsInRoot()
        val first = compose.onNodeWithText(favorites.first().label).getUnclippedBoundsInRoot()

        // The row is taller than its text, so the gap between the rows is what is measured.
        assertTrue("${first.top - totals.bottom}", first.top - totals.bottom >= 24.dp)
    }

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

        waitForDescription("1 h 15 min de uso hoy")
        compose.onNodeWithContentDescription("1 desbloqueo").assertExists()
        // What is seen next to each icon.
        compose.onNodeWithText("1 h 15 min", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("1", useUnmergedTree = true).assertExists()
    }

    @Test
    fun aNewMinuteAndAnUnlockUpdateTheHomePageInView() {
        open()
        waitForDescription("0 h 0 min de uso hoy")

        at("10:01")
        broadcast(Intent.ACTION_TIME_TICK)
        waitForDescription("0 h 1 min de uso hoy")

        unlock()
        waitForDescription("1 desbloqueo")
    }

    @Test
    fun theTotalsStartAgainWhenTheDayChangesInView() {
        unlock()
        open()
        waitForDescription("1 desbloqueo")

        app.clock.set(Instant.parse("2026-12-16T00:00:00Z"))
        broadcast(Intent.ACTION_TIME_TICK)

        waitForDescription("0 desbloqueos")
    }

    @Test
    fun theCountSurvivesANewProcessWithoutCountingTheTimeItWasDead() {
        unlock()
        at("10:20")
        app.dayUsageTracker.observe()
        killTheProcess()

        at("12:00")
        app.startDayUsageCount()
        open()
        waitForDescription("0 h 20 min de uso hoy")
        compose.onNodeWithContentDescription("1 desbloqueo").assertExists()

        at("12:05")
        screenOff()
        // Showing the screen lets a few milliseconds pass since the boot.
        val kept = checkNotNull(stored())
        assertEquals(usage(25, 1), kept.copy(usageTime = Duration.ofMinutes(kept.usageTime.toMinutes())))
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

        at("10:10:59")
        event()
        assertEquals(usage(10, 0), stored())

        at("10:11")
        event()
        assertEquals(usage(11, 0), stored())
    }

    @Test
    fun aLookBetweenTheScreenGoingOffAndItsBroadcastKeepsTheTime() {
        at("10:30")
        goDark()
        app.dayUsageTracker.observe()
        broadcast(Intent.ACTION_SCREEN_OFF)

        assertEquals(usage(30, 0), stored())
    }

    @Test
    fun whenTheScreenOffBroadcastNeverArrivesTheOpenTimeIsDropped() {
        goDark()
        at("12:00")
        // Without a lock the phone is in use as soon as the screen is on again.
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(false)
        screenOn()
        at("12:05")
        screenOff()

        assertEquals(usage(5, 0), stored())
    }

    @Test
    fun anUnlockThatArrivesAfterTheScreenWentOffCountsNoTime() {
        at("10:10")
        screenOff()
        broadcast(Intent.ACTION_USER_PRESENT)
        at("12:00")
        shadowOf(app.getSystemService(PowerManager::class.java)).setIsInteractive(true)
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(false)
        app.dayUsageTracker.observe()

        assertEquals(usage(10, 1), stored())
    }

    @Test
    fun aJumpOfTheClockAddsNothingEvenBeforeItsBroadcast() {
        at("10:05")
        app.dayUsageTracker.observe()
        app.clock.set(Instant.parse("2026-12-15T15:00:00Z"))
        app.dayUsageTracker.observe()

        assertEquals(usage(5, 0), stored())
    }
}
