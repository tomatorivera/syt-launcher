package tomatorivera.syt.launcher

import android.content.ComponentName
import android.content.Intent
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import androidx.test.core.app.ApplicationProvider
import java.time.DayOfWeek
import java.time.LocalDateTime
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
import tomatorivera.syt.launcher.rules.BlockCause
import tomatorivera.syt.launcher.rules.BlockDuringRule
import tomatorivera.syt.launcher.rules.BlockedAttempt
import tomatorivera.syt.launcher.rules.Rule
import tomatorivera.syt.launcher.rules.ScheduledSlot
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.TimeSlot

/** The clock of [TestSytApplication] is fixed at 10:00. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class ControlServiceTest {
    private val app = ApplicationProvider.getApplicationContext<SytApplication>()
    private lateinit var service: ControlService

    @Before
    fun startService() {
        service = Robolectric.setupService(ControlService::class.java)
        service.onServiceConnected()
        for (pkg in listOf(INSTAGRAM, OTHER, KEYBOARD_PACKAGE, app.packageName)) {
            shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(pkg, ACTIVITY))
        }
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(INSTAGRAM, "com.instagram.MainActivity"))
    }

    private fun rule(name: String, pkg: String, start: Int, end: Int, active: Boolean = true, id: Long = Rule.NEW_ID) =
        BlockDuringRule(
            id, name, active, setOf(Target.App(pkg)),
            listOf(ScheduledSlot(TimeSlot(LocalTime.of(start, 0), LocalTime.of(end, 0)), DayOfWeek.entries.toSet())),
        )

    private fun save(rule: BlockDuringRule) = runBlocking { app.ruleRepository.save(rule) }

    private fun windowChanged(pkg: String, className: String = ACTIVITY) {
        val event = AccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
        event.packageName = pkg
        event.className = className
        event.eventTime = SystemClock.uptimeMillis()
        service.onAccessibilityEvent(event)
    }

    /** Sends events for [pkg] until the service reacts (it loads the rules in the background), or gives up. */
    private fun openedBlockScreen(pkg: String): Intent? {
        repeat(ATTEMPTS) {
            windowChanged(pkg)
            shadowOf(app).nextStartedActivity?.let { return it }
            Thread.sleep(POLL_MS)
        }
        return null
    }

    private fun loaded(pkg: String, rule: BlockDuringRule) {
        save(rule)
        assertNotNull(openedBlockScreen(pkg))
    }

    @Test
    fun aBlockedAppOpensTheBlockScreenWithItsDataAndRecordsTheAttempt() {
        save(rule("Work", INSTAGRAM, 9, 17, id = Rule.NEW_ID))

        val intent = openedBlockScreen(INSTAGRAM)

        assertNotNull(intent)
        assertEquals(BlockScreenActivity::class.java.name, intent?.component?.className)
        val request = BlockRequest.from(intent ?: return)
        assertEquals(INSTAGRAM, request?.packageName)
        assertEquals(listOf("Work"), request?.causeNames)
        assertEquals(LocalDateTime.of(2026, 12, 15, 17, 0), request?.releasesAt)
        val expected = BlockedAttempt(
            Target.App(INSTAGRAM),
            LocalDateTime.of(2026, 12, 15, 10, 0),
            listOf(BlockCause.ByRule(1, "Work")),
        )
        repeat(ATTEMPTS) {
            if (runBlocking { app.blockedAttempts.all() }.isEmpty()) Thread.sleep(POLL_MS)
        }
        assertEquals(expected, runBlocking { app.blockedAttempts.all() }.first())
    }

    @Test
    fun anAllowOnlyRuleBlocksOutsideItsSlotAndTellsWhenItReleases() {
        runBlocking {
            app.ruleRepository.save(
                AllowOnlyRule(
                    Rule.NEW_ID, "Lunch", true, setOf(Target.App(INSTAGRAM)),
                    listOf(ScheduledSlot.everyDay(TimeSlot(LocalTime.of(13, 0), LocalTime.of(14, 0)))),
                ),
            )
        }

        val request = openedBlockScreen(INSTAGRAM)?.let(BlockRequest::from)

        assertEquals(listOf("Lunch"), request?.causeNames)
        assertEquals(LocalDateTime.of(2026, 12, 15, 13, 0), request?.releasesAt)
    }

    @Test
    fun severalEventsOfTheSameLaunchOpenTheScreenAndRecordTheAttemptOnce() {
        save(rule("Work", INSTAGRAM, 9, 17))
        assertNotNull(openedBlockScreen(INSTAGRAM))

        windowChanged(INSTAGRAM, className = "com.instagram.MainActivity")
        windowChanged(INSTAGRAM)
        Thread.sleep(POLL_MS * 4)

        assertNull(shadowOf(app).nextStartedActivity)
        assertEquals(1, runBlocking { app.blockedAttempts.all() }.size)
    }

    @Test
    fun anotherWindowEndsTheAttemptSoTheNextOpeningBlocksAgain() {
        save(rule("Work", INSTAGRAM, 9, 17))
        assertNotNull(openedBlockScreen(INSTAGRAM))

        windowChanged(OTHER)
        windowChanged(INSTAGRAM)

        assertNotNull(shadowOf(app).nextStartedActivity)
    }

    @Test
    fun anAllowedAppOrOneInNoRuleOpensNothing() {
        loaded(INSTAGRAM, rule("Work", INSTAGRAM, 9, 17))
        save(rule("Night", OTHER, 20, 22))
        Thread.sleep(POLL_MS * 4)

        windowChanged(OTHER)
        windowChanged("com.unrelated.app")

        assertNull(shadowOf(app).nextStartedActivity)
    }

    @Test
    fun sytItselfAndKeyboardsOpenNothing() {
        save(rule("Self", app.packageName, 9, 17))
        loaded(INSTAGRAM, rule("Work", INSTAGRAM, 9, 17))
        save(rule("Keyboard", KEYBOARD_PACKAGE, 9, 17))
        Thread.sleep(POLL_MS * 4)

        windowChanged(app.packageName)
        windowChanged(KEYBOARD_PACKAGE, className = "android.inputmethodservice.SoftInputWindow")
        windowChanged("com.android.systemui")

        assertNull(shadowOf(app).nextStartedActivity)
    }

    @Test
    fun otherEventTypesOpenNothing() {
        loaded(INSTAGRAM, rule("Work", INSTAGRAM, 9, 17))
        val event = AccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
        event.packageName = INSTAGRAM
        event.className = ACTIVITY

        service.onAccessibilityEvent(event)

        assertNull(shadowOf(app).nextStartedActivity)
    }

    @Test
    fun aChangeInTheRulesAppliesWithoutRestartingTheService() {
        val id = save(rule("Work", INSTAGRAM, 9, 17))
        assertNotNull(openedBlockScreen(INSTAGRAM))

        runBlocking { app.ruleRepository.setActive(id, false) }
        var stillBlocked = true
        repeat(ATTEMPTS) {
            if (stillBlocked) {
                windowChanged(OTHER)
                windowChanged(INSTAGRAM)
                stillBlocked = shadowOf(app).nextStartedActivity != null
                if (stillBlocked) Thread.sleep(POLL_MS)
            }
        }

        assertEquals(false, stillBlocked)
    }

    @Test
    fun startAndStopAreLogged() {
        service.onDestroy()

        val log = DiagnosticLog.current.readAll()
        assertEquals(true, log.contains("Control service started"))
        assertEquals(true, log.contains("Control service stopped"))
    }

    private companion object {
        const val INSTAGRAM = "com.instagram.android"
        const val OTHER = "com.twitter.android"
        const val KEYBOARD_PACKAGE = "com.some.keyboard"
        const val ACTIVITY = "com.example.MainActivity"
        const val ATTEMPTS = 100
        const val POLL_MS = 50L
    }
}
