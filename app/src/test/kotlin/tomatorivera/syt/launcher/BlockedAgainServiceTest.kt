package tomatorivera.syt.launcher

import android.content.ComponentName
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import androidx.test.core.app.ApplicationProvider
import java.time.DayOfWeek
import java.time.LocalTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.rules.BlockDuringRule
import tomatorivera.syt.launcher.rules.ScheduledSlot
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.TimeSlot

/** Opening a blocked app again after going back to a screen of syt. The clock of [TestSytApplication] is at 10:00. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class BlockedAgainServiceTest {
    private val app = ApplicationProvider.getApplicationContext<SytApplication>()
    private lateinit var service: ControlService

    @Before
    fun startServiceWithInstagramBlocked() {
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(INSTAGRAM, ACTIVITY))
        service = Robolectric.setupService(ControlService::class.java)
        service.onServiceConnected()
        awaitUntil("the alarm of the connected service") {
            DiagnosticLog.current.readAll().contains("because the control service connected")
        }
        val slot = ScheduledSlot(TimeSlot(LocalTime.of(9, 0), LocalTime.of(11, 0)), DayOfWeek.entries.toSet())
        runBlocking { app.ruleRepository.save(BlockDuringRule(0, "Morning", true, setOf(Target.App(INSTAGRAM)), listOf(slot))) }
        awaitUntil("the service to load the rule") { service.loadedRestrictions.rules.isNotEmpty() }
    }

    private fun windowChanged(pkg: String, className: String = ACTIVITY) {
        val event = AccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
        event.packageName = pkg
        event.className = className
        event.eventTime = SystemClock.uptimeMillis()
        service.onAccessibilityEvent(event)
    }

    private fun blockedPackageShown() = shadowOf(app).nextStartedActivity?.let(BlockRequest::from)?.packageName

    @Test
    fun goingToTheLauncherAndOpeningItAgainBlocksAgain() {
        windowChanged(INSTAGRAM)
        assertEquals(INSTAGRAM, blockedPackageShown())
        windowChanged(app.packageName, BlockScreenActivity::class.java.name)

        windowChanged(app.packageName, LauncherActivity::class.java.name)
        windowChanged(INSTAGRAM)

        assertEquals(INSTAGRAM, blockedPackageShown())
    }

    @Test
    fun lateEventsOfTheCoveredAppAreStillTheSameAttempt() {
        windowChanged(INSTAGRAM)
        assertEquals(INSTAGRAM, blockedPackageShown())

        windowChanged(app.packageName, BlockScreenActivity::class.java.name)
        // A window of syt that is not a screen of its own, like a menu.
        windowChanged(app.packageName, "android.widget.FrameLayout")
        windowChanged(INSTAGRAM)

        assertNull(blockedPackageShown())
    }

    private companion object {
        const val INSTAGRAM = "com.instagram.android"
        const val ACTIVITY = "com.instagram.android.MainActivity"
    }
}
