package tomatorivera.syt.launcher

import android.app.AlarmManager
import android.content.ComponentName
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import androidx.test.core.app.ApplicationProvider
import java.time.Instant
import java.time.LocalDateTime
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
import tomatorivera.syt.launcher.rules.BlockCause
import tomatorivera.syt.launcher.rules.Target

/** The clock of [TestSytApplication] is fixed at 10:00 on 2026-12-15. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class ManualBlockServiceTest {
    private val app = ApplicationProvider.getApplicationContext<SytApplication>()
    private lateinit var service: ControlService

    @Before
    fun startService() {
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(INSTAGRAM, ACTIVITY))
        service = Robolectric.setupService(ControlService::class.java)
        service.onServiceConnected()
        awaitUntil("the alarm of the connected service") { logged("because the control service connected") }
    }

    private fun logged(text: String) = DiagnosticLog.current.readAll().contains(text)

    private fun windowChanged(pkg: String) {
        val event = AccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
        event.packageName = pkg
        event.className = ACTIVITY
        event.eventTime = SystemClock.uptimeMillis()
        service.onAccessibilityEvent(event)
    }

    private fun startManualBlock(end: LocalDateTime) =
        runBlocking { app.manualBlockRepository.create(setOf(Target.App(INSTAGRAM)), LocalDateTime.of(2026, 12, 15, 10, 0), end) }

    @Test
    fun startingABlockOnTheAppInTheForegroundOpensTheBlockScreenAndLeavesAnAlarmForItsEnd() {
        windowChanged(INSTAGRAM)
        assertNull(shadowOf(app).nextStartedActivity)

        startManualBlock(LocalDateTime.of(2026, 12, 15, 11, 30))
        awaitUntil("the service to load the manual block") { service.loadedRestrictions.manualBlocks.isNotEmpty() }
        shadowOf(Looper.getMainLooper()).idle()

        val request = shadowOf(app).nextStartedActivity?.let(BlockRequest::from)
        assertNotNull(request)
        assertEquals(INSTAGRAM, request?.packageName)
        assertEquals(listOf("Bloqueo manual"), request?.causeNames)
        assertEquals(LocalDateTime.of(2026, 12, 15, 11, 30), request?.releasesAt)
        val alarm = shadowOf(app.getSystemService(AlarmManager::class.java)).peekNextScheduledAlarm()
        assertEquals(Instant.parse("2026-12-15T11:30:00Z").toEpochMilli(), alarm?.triggerAtTime)
    }

    @Test
    fun anAppOpenedDuringTheBlockIsBlockedAndRecordsTheManualCause() {
        startManualBlock(LocalDateTime.of(2026, 12, 15, 11, 30))
        awaitUntil("the service to load the manual block") { service.loadedRestrictions.manualBlocks.isNotEmpty() }

        windowChanged(INSTAGRAM)

        assertEquals(listOf("Bloqueo manual"), shadowOf(app).nextStartedActivity?.let(BlockRequest::from)?.causeNames)
        awaitUntil("the attempt to be recorded") { runBlocking { app.blockedAttempts.all() }.isNotEmpty() }
        assertEquals(
            listOf(BlockCause.ByManualBlock(1, LocalDateTime.of(2026, 12, 15, 11, 30))),
            runBlocking { app.blockedAttempts.all() }.single().causes,
        )
    }

    private companion object {
        const val INSTAGRAM = "com.instagram.android"
        const val ACTIVITY = "com.example.MainActivity"
    }
}
