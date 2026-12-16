package tomatorivera.syt.launcher

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.rules.BlockCause
import tomatorivera.syt.launcher.rules.DoNotDisturbRule
import tomatorivera.syt.launcher.rules.Target

/** The clock of [TestSytApplication] is fixed at 10:00 on 2026-12-15. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class DoNotDisturbServiceTest {
    private val app = ApplicationProvider.getApplicationContext<SytApplication>()
    private val notifications get() = app.getSystemService(NotificationManager::class.java)
    private lateinit var service: ControlService

    @Before
    fun startService() {
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(INSTAGRAM, ACTIVITY))
    }

    private fun connectService() {
        service = Robolectric.setupService(ControlService::class.java)
        service.onServiceConnected()
        awaitUntil("the alarm of the connected service") { logged("because the control service connected") }
        runBlocking { app.ruleRepository.save(DoNotDisturbRule(0, "Focus", true, setOf(Target.App(INSTAGRAM)))) }
        awaitUntil("the service to load the rule") { service.loadedRestrictions.rules.isNotEmpty() }
    }

    private fun logged(text: String) = DiagnosticLog.current.readAll().contains(text)

    private fun windowChanged(pkg: String) {
        val event = AccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
        event.packageName = pkg
        event.className = ACTIVITY
        event.eventTime = SystemClock.uptimeMillis()
        service.onAccessibilityEvent(event)
    }

    /** What Android does when Do Not Disturb changes: the new filter, and the broadcast that announces it. */
    private fun setFilter(filter: Int) {
        shadowOf(notifications).setNotificationPolicyAccessGranted(true)
        notifications.setInterruptionFilter(filter)
        app.sendBroadcast(Intent(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED))
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun turningItOnWithTheTargetInTheForegroundOpensTheBlockScreenUntilItIsTurnedOff() {
        connectService()
        windowChanged(INSTAGRAM)
        assertNull(shadowOf(app).nextStartedActivity)

        setFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)

        val request = shadowOf(app).nextStartedActivity?.let(BlockRequest::from)
        assertNotNull(request)
        assertEquals(INSTAGRAM, request?.packageName)
        assertEquals(listOf("No molestar está activo"), request?.causeNames)
        assertTrue(request?.awaitsDoNotDisturb == true)
        assertNull(request?.releasesAt)
        assertTrue(logged("Do Not Disturb changed: on (interruption filter 2)"))
    }

    @Test
    fun everyModeOtherThanAllCountsAsActive() {
        connectService()
        for (filter in listOf(
            NotificationManager.INTERRUPTION_FILTER_PRIORITY,
            NotificationManager.INTERRUPTION_FILTER_ALARMS,
            NotificationManager.INTERRUPTION_FILTER_NONE,
        )) {
            setFilter(filter)
            assertTrue("filter $filter", app.doNotDisturb.isActive)
        }
        setFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
        assertFalse(app.doNotDisturb.isActive)
    }

    @Test
    fun turningItOffOpensNothing() {
        connectService()
        windowChanged(INSTAGRAM)

        setFilter(NotificationManager.INTERRUPTION_FILTER_ALL)

        assertNull(shadowOf(app).nextStartedActivity)
        assertTrue(logged("Do Not Disturb changed: off (interruption filter 1)"))
    }

    @Test
    fun anAppOpenedWhileItIsOnIsBlockedAndRecordsTheRuleAsCause() {
        notifications.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE)
        connectService()
        assertTrue(app.doNotDisturb.isActive)

        windowChanged(INSTAGRAM)

        assertEquals(listOf("No molestar está activo"), shadowOf(app).nextStartedActivity?.let(BlockRequest::from)?.causeNames)
        awaitUntil("the attempt to be recorded") { runBlocking { app.blockedAttempts.all() }.isNotEmpty() }
        assertEquals(
            listOf(BlockCause.ByRule(1, "Focus")),
            runBlocking { app.blockedAttempts.all() }.single().causes,
        )
    }

    @Test
    fun stopsListeningWhenTheServiceIsDestroyed() {
        connectService()
        service.onDestroy()
        val before = DiagnosticLog.current.readAll().lines().count { it.contains("Do Not Disturb changed") }

        setFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)

        assertEquals(before, DiagnosticLog.current.readAll().lines().count { it.contains("Do Not Disturb changed") })
    }

    @Test
    fun watchingTwiceReplacesTheFirstWatch() {
        var first = 0
        var second = 0
        app.doNotDisturb.watch { first++ }
        app.doNotDisturb.watch { second++ }

        setFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        app.doNotDisturb.stop()

        assertEquals(0, first)
        assertEquals(1, second)
        assertEquals(0, shadowOf(app).registeredReceivers.count { it.intentFilter.hasAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED) })
    }

    private companion object {
        const val INSTAGRAM = "com.instagram.android"
        const val ACTIVITY = "com.example.MainActivity"
    }
}
